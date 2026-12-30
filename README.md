# hookstream-engine

[![CI](https://github.com/Damianp99/hookstream-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/Damianp99/hookstream-engine/actions/workflows/ci.yml)

A webhook and event delivery engine built with Java 21 and Spring Boot 3.5. Producers publish
domain events over REST, the engine fans them out to every subscribed endpoint, signs each request
with HMAC-SHA256, retries failures with exponential backoff, parks exhausted deliveries in a
dead-letter queue, and lets operators replay them.

The design follows the model used by public webhook platforms such as Stripe and GitHub: at-least-once
delivery, a signature the receiver can verify, and a full audit trail of every attempt.

## Architecture

```mermaid
flowchart LR
    Producer[Event Producer] -->|POST /api/v1/events| API[REST API]
    Operator[Operator] -->|Endpoints / Replay API| API

    API -->|Persist event & deliveries| PG[(PostgreSQL)]
    API -.->|After DB commit| KafkaMain[[Kafka: hookstream.deliveries]]

    KafkaMain --> Worker[DeliveryWorker & DeliveryDispatcher]
    Worker -->|HTTP POST + HMAC-SHA256| Target[Webhook Receiver]
    Worker -->|Record attempt & status| PG

    Worker -->|Retryable failure: schedule backoff| PG
    Scheduler[RetryScheduler] -->|Poll due retries| PG
    Scheduler -->|Re-enqueue| KafkaMain

    Worker -->|Exhausted or non-retryable 4xx| KafkaDLT[[Kafka: hookstream.deliveries.dlt]]
    Operator -.->|POST .../replay| PG
```

## Features

- Endpoint registry with per-endpoint signing secret, event type filters (including the "*" wildcard), and secret rotation
- Event ingestion with optional Idempotency-Key header to avoid duplicate fan-out
- Delivery jobs published to Kafka only after the database transaction commits
- Signed requests: X-HookStream-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256 of "t.body">
- Exponential backoff with jitter, retry schedule stored in PostgreSQL
- Retry classification: network errors, 5xx, 408 and 429 are retried; other 4xx go straight to the DLQ
- Dead-letter parking (status DEAD_LETTERED plus a message on hookstream.deliveries.dlt)
- Manual replay of a single delivery or of the whole DLQ
- Attempt audit log with status code, latency and error per attempt
- RFC 9457 problem details for every API error
- OpenAPI 3 specification and interactive Swagger UI
- Micrometer metrics and a delivery backlog health indicator

## Tech stack

Java 21, Spring Boot 3.5 (Web, Data JPA, Validation, Actuator), Spring Kafka, springdoc-openapi,
PostgreSQL 16, Flyway, Micrometer with Prometheus, JUnit 5, Mockito, AssertJ, Testcontainers,
Awaitility, JaCoCo, Docker, GitHub Actions.

## Running locally

### Full stack with Docker (one command)

Requirements: Docker with Compose v2.

    docker compose up --build

This starts PostgreSQL, Kafka, and the HookStream Engine service on http://localhost:8081.

### Local Maven run (infrastructure in Docker)

Requirements: JDK 21, Maven 3.9, Docker.

    docker compose up -d postgres kafka
    mvn spring-boot:run

The service listens on http://localhost:8081:

- Swagger UI: http://localhost:8081/swagger-ui.html
- OpenAPI JSON: http://localhost:8081/v3/api-docs
- Actuator health: http://localhost:8081/actuator/health

Run the tests:

    mvn test      # unit tests
    mvn verify    # unit and integration tests (needs Docker for Testcontainers)

## Quickstart with curl

Register an endpoint. The response contains the signing secret, which is shown in full only here
and on rotation:

    curl -s -X POST localhost:8081/api/v1/endpoints \
      -H 'Content-Type: application/json' \
      -d '{"url":"https://webhook.site/your-id","eventTypes":["order.paid","order.refunded"]}'

Publish an event:

    curl -s -X POST localhost:8081/api/v1/events \
      -H 'Content-Type: application/json' \
      -H 'Idempotency-Key: order-42-paid' \
      -d '{"type":"order.paid","data":{"orderId":"ord_42","amount":1999,"currency":"EUR"}}'

Inspect deliveries and their attempts:

    curl -s 'localhost:8081/api/v1/deliveries?status=DEAD_LETTERED'
    curl -s localhost:8081/api/v1/deliveries/{deliveryId}/attempts

Replay one delivery, or everything in the DLQ. Manual replay only works on deliveries in a terminal state (DELIVERED, FAILED, DEAD_LETTERED); a PENDING or RETRY_SCHEDULED delivery returns 409:

    curl -s -X POST localhost:8081/api/v1/deliveries/{deliveryId}/replay
    curl -s -X POST 'localhost:8081/api/v1/deliveries/dead-letters/replay?limit=50'

Rotate a secret:

    curl -s -X POST localhost:8081/api/v1/endpoints/{endpointId}/rotate-secret

## Endpoint URL rules

Endpoint URLs are checked when an endpoint is registered and again when it is updated:

- the URL must be an absolute, well formed http or https URL with a host and no user info;
- only https is accepted by default. Set HOOKSTREAM_ALLOW_HTTP=true to allow http in local development;
- the host is resolved and every address is checked. Loopback, private (RFC 1918), carrier-grade NAT (100.64.0.0/10), link-local, unique local IPv6, multicast, unspecified and reserved ranges are rejected, including IPv4-mapped IPv6 forms and the cloud metadata address 169.254.169.254. localhost, *.localhost, *.local and *.internal names are rejected too;
- a rejected URL returns 400 with problem type invalid-endpoint-url.

The same check runs again before every delivery attempt, so a DNS record that later points to a private address is blocked and the delivery is dead-lettered. Redirects are never followed. To deliver to a receiver on localhost during development, set HOOKSTREAM_ALLOW_PRIVATE_TARGETS=true together with HOOKSTREAM_ALLOW_HTTP=true.

## Stuck PENDING deliveries

A delivery stays PENDING when its job never reached Kafka or the worker stopped before writing the outcome. The scheduler re-enqueues PENDING deliveries that have not been updated for hookstream.recovery.pending-stale-after (default 5 minutes). Delivery is at-least-once, so receivers should deduplicate on the X-HookStream-Delivery header.

## API

Interactive documentation is available at `/swagger-ui.html` and the raw OpenAPI 3 JSON at `/v3/api-docs`.

| Method | Path | Description |
|---|---|---|
| POST | /api/v1/endpoints | Register an endpoint |
| GET | /api/v1/endpoints | List endpoints (secrets masked) |
| GET | /api/v1/endpoints/{id} | Get one endpoint |
| PUT | /api/v1/endpoints/{id} | Update URL, event types, active flag |
| POST | /api/v1/endpoints/{id}/rotate-secret | Issue a new signing secret |
| POST | /api/v1/events | Ingest an event and fan out deliveries |
| GET | /api/v1/deliveries | Search deliveries by status or endpoint |
| GET | /api/v1/deliveries/{id} | Delivery details |
| GET | /api/v1/deliveries/{id}/attempts | Attempt audit log |
| POST | /api/v1/deliveries/{id}/replay | Replay a delivery in a terminal state (DELIVERED, FAILED, DEAD_LETTERED). Returns 409 for PENDING or RETRY_SCHEDULED |
| POST | /api/v1/deliveries/dead-letters/replay | Replay parked deliveries |

## Verifying a signature on the receiver side

    signed_payload = timestamp + "." + raw_request_body
    expected = hex(HMAC_SHA256(secret, signed_payload))
    accept if constant_time_equals(expected, v1) and abs(now - timestamp) <= 5 minutes

WebhookSigner.verify in this repository implements the same check and is covered by unit tests.

## Configuration

| Property | Default | Meaning |
|---|---|---|
| hookstream.retry.max-attempts | 6 | Attempts before a delivery is dead-lettered |
| hookstream.retry.initial-delay | PT10S | Delay after the first failure |
| hookstream.retry.multiplier | 2.0 | Backoff growth factor |
| hookstream.retry.max-delay | PT1H | Upper bound for a single delay |
| hookstream.retry.jitter | 0.2 | Random spread, +/- 20 percent |
| hookstream.http.request-timeout | PT10S | Timeout for the receiver to answer |
| hookstream.health.dead-letter-threshold | 100 | DLQ size that turns health to DEGRADED |

See ARCHITECTURE.md for the design decisions and trade-offs.

## License

MIT
