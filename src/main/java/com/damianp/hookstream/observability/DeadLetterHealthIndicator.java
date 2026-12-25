package com.damianp.hookstream.observability;

import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.repository.DeliveryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("deliveryBacklog")
public class DeadLetterHealthIndicator implements HealthIndicator {

    private final DeliveryRepository deliveryRepository;
    private final long deadLetterThreshold;

    public DeadLetterHealthIndicator(DeliveryRepository deliveryRepository,
                                     @Value("${hookstream.health.dead-letter-threshold:100}") long deadLetterThreshold) {
        this.deliveryRepository = deliveryRepository;
        this.deadLetterThreshold = deadLetterThreshold;
    }

    @Override
    public Health health() {
        long deadLettered = deliveryRepository.countByStatus(DeliveryStatus.DEAD_LETTERED);
        long retrying = deliveryRepository.countByStatus(DeliveryStatus.RETRY_SCHEDULED);
        long pending = deliveryRepository.countByStatus(DeliveryStatus.PENDING);
        Health.Builder builder = deadLettered > deadLetterThreshold ? Health.status("DEGRADED") : Health.up();
        return builder
                .withDetail("pending", pending)
                .withDetail("retryScheduled", retrying)
                .withDetail("deadLettered", deadLettered)
                .withDetail("deadLetterThreshold", deadLetterThreshold)
                .build();
    }
}
