package com.damianp.hookstream.messaging;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.service.DeliveriesCreated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Sends delivery job ids to Kafka only after the database transaction that created them
 * has committed. Jobs that never reach Kafka are not lost: the row stays PENDING and can be
 * picked up again through the replay API. Since the stale PENDING recovery, RetryScheduler
     * re-enqueues such rows automatically; the replay API only accepts terminal deliveries.
 */
@Component
public class DeliveryJobPublisher {

    private static final Logger log = LoggerFactory.getLogger(DeliveryJobPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final HookstreamProperties properties;

    public DeliveryJobPublisher(KafkaTemplate<String, String> kafkaTemplate, HookstreamProperties properties) {
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDeliveriesCreated(DeliveriesCreated event) {
        event.deliveryIds().forEach(this::publish);
    }

    public void publish(UUID deliveryId) {
        String id = deliveryId.toString();
        kafkaTemplate.send(properties.topics().deliveries(), id, id)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.warn("Failed to enqueue delivery {}", id, ex);
                    }
                });
    }
}
