# Architecture

## Flow

    producer --POST /events--> EventService
                                 | 1 tx: insert event + one delivery row per subscribed endpoint
                                 v
                      AFTER_COMMIT: DeliveryJobPublisher --> Kafka hookstream.deliveries (key = delivery id)
                                                                   |
                                                                   v
                                                   DeliveryWorker (consumer group, 3 threads)
                                                                   |
                                                                   v
                                     DeliveryDispatcher: sign + HTTP POST (outside any DB tx)
                                                                   |
                                   short tx: write attempt row, update delivery status
                                     |                 |                       |
                                 DELIVERED      RETRY_SCHEDULED          DEAD_LETTERED
                                                (next_attempt_at)       + hookstream.deliveries.dlt
                                                       |                       |
                                         RetryScheduler polls due rows   replay API resets to PENDING
                                         and re-enqueues them             and re-enqueues

## Delivery state machine

    PENDING -> DELIVERED
    PENDING -> RETRY_SCHEDULED -> PENDING (when due)
    PENDING -> DEAD_LETTERED (attempts exhausted or permanent 4xx)
    DELIVERED | FAILED | DEAD_LETTERED -> PENDING (manual replay, attempt counter reset)

Manual replay is only allowed from a terminal state (DELIVERED, FAILED, DEAD_LETTERED). PENDING and
RETRY_SCHEDULED deliveries are rejected with 409; stale PENDING rows are recovered by the scheduler.

The dispatcher only acts on rows in PENDING. A stale or duplicated Kafka message for a delivery that
already moved on is ignored, which keeps the consumer idempotent.

## Design decisions

**Database is the source of truth, Kafka is the work queue.** Every delivery exists as a row before
any message is sent. If the broker is down when a transaction commits, the row stays PENDING and can
be re-enqueued by the scheduler once it has been stale for hookstream.recovery.pending-stale-after.
This avoids the dual-write problem without a full outbox table, which is acceptable here
because losing a job is recovered automatically. payflow-ledger shows the full outbox variant.

**Retries scheduled in PostgreSQL, not in delayed topics.** Backoff delays range from seconds to an
hour. Delayed Kafka topics need one topic per delay tier and block partitions while waiting. A
next_attempt_at column with an index is simpler, survives restarts, and is easy to query when
debugging. Optimistic locking (@Version) makes the poller safe with several instances running.

**HTTP call outside the transaction.** Receivers can be slow. Holding a database connection for up to
the request timeout would exhaust the pool under load, so the call happens first and the result is
written in a short transaction afterwards.

**Retry classification.** Network errors, timeouts, 5xx, 408 and 429 are transient. Other 4xx codes
mean the receiver rejects the request on purpose (for example 410 Gone), so the delivery goes straight
to the DLQ where an operator can fix the endpoint and replay.

**Signature format.** t=<timestamp>,v1=<hmac> over "timestamp.body". Including the timestamp in the
signed content lets receivers reject replayed requests, and the v1 prefix leaves room for a future
algorithm without breaking existing receivers. Comparison uses MessageDigest.isEqual to avoid timing
leaks.

**At-least-once delivery.** A receiver may see the same delivery twice (for example after a crash
between the HTTP call and the status update). Each request carries X-HookStream-Delivery so receivers
can deduplicate.

## Observability

- hookstream.delivery.attempts counter tagged by outcome and status class (2xx, 5xx, network_error)
- hookstream.delivery.latency timer with percentile histogram
- hookstream.delivery.dead_lettered counter
- /actuator/health includes deliveryBacklog with pending, retry and DLQ counts

## Possible next steps

- Per-endpoint circuit breaker to pause deliveries to a receiver that keeps failing
- Secret rotation grace period with two valid signatures during the overlap
- Retention job for old attempts
- Outbox table for strict no-loss enqueue

## Endpoint URL policy

WebhookTargetPolicy validates endpoint URLs on registration, on update and before each delivery
attempt. It requires a well formed absolute URL, https unless hookstream.http.allow-http is enabled,
and rejects hosts that resolve to loopback, private, link-local, unique local, multicast or metadata
addresses. The HTTP client never follows redirects (Redirect.NEVER), so a public receiver cannot
redirect a delivery to an internal address.
