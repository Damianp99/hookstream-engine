package com.damianp.hookstream.retry;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.messaging.DeliveryJobPublisher;
import com.damianp.hookstream.repository.DeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Retries are scheduled in PostgreSQL rather than in delayed Kafka topics, so they survive
 * restarts and can be inspected with plain SQL. The optimistic lock on each row makes it safe
 * to run several instances: only one of them moves a due retry back to PENDING.
 *
 * The same poll also re-enqueues PENDING deliveries that stayed untouched longer than
 * hookstream.recovery.pending-stale-after. This recovers jobs that never reached Kafka or whose
 * worker stopped before recording an outcome.
 */
@Component
public class RetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final DeliveryRepository deliveryRepository;
    private final DeliveryJobPublisher jobPublisher;
    private final RetryProperties properties;
    private final Clock clock;
    private final Duration pendingStaleAfter;

    public RetryScheduler(DeliveryRepository deliveryRepository, DeliveryJobPublisher jobPublisher,
                          RetryProperties properties, Clock clock,
                          @Value("${hookstream.recovery.pending-stale-after:PT5M}") Duration pendingStaleAfter) {
        this.deliveryRepository = deliveryRepository;
        this.jobPublisher = jobPublisher;
        this.properties = properties;
        this.clock = clock;
        this.pendingStaleAfter = pendingStaleAfter;
    }

    @Scheduled(fixedDelayString = "${hookstream.retry.poll-interval:PT2S}")
    public void enqueueDueRetries() {
        Instant now = clock.instant();
        List<Delivery> due = deliveryRepository.findDueRetries(now, PageRequest.of(0, properties.batchSize()));
        for (Delivery delivery : due) {
            try {
                delivery.markQueued(now);
                deliveryRepository.save(delivery);
                jobPublisher.publish(delivery.getId());
            } catch (ObjectOptimisticLockingFailureException e) {
                log.debug("Retry for delivery {} already claimed", delivery.getId());
            }
        }
        requeueStalePending(now);
    }

    void requeueStalePending(Instant now) {
        Instant cutoff = now.minus(pendingStaleAfter);
        List<Delivery> stale = deliveryRepository.findStalePending(cutoff, PageRequest.of(0, properties.batchSize()));
        for (Delivery delivery : stale) {
            try {
                delivery.markRequeued(now);
                deliveryRepository.save(delivery);
                jobPublisher.publish(delivery.getId());
                log.info("Re-enqueued stale PENDING delivery {}", delivery.getId());
            } catch (ObjectOptimisticLockingFailureException e) {
                log.debug("Stale delivery {} was updated concurrently", delivery.getId());
            }
        }
    }
}
