package com.damianp.hookstream.observability;

import com.damianp.hookstream.delivery.DeliveryAttemptRecorded;
import com.damianp.hookstream.domain.DeliveryStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class DeliveryMetrics {

    private final MeterRegistry registry;
    private final Timer latency;
    private final Counter deadLettered;

    public DeliveryMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.latency = Timer.builder("hookstream.delivery.latency")
                .description("Time spent waiting for the receiver to answer")
                .publishPercentileHistogram()
                .register(registry);
        this.deadLettered = Counter.builder("hookstream.delivery.dead_lettered")
                .description("Deliveries parked in the dead-letter queue")
                .register(registry);
    }

    @EventListener
    public void onAttempt(DeliveryAttemptRecorded event) {
        latency.record(Duration.ofMillis(event.durationMs()));
        registry.counter("hookstream.delivery.attempts",
                "outcome", event.success() ? "success" : "failure",
                "status_class", statusClass(event.statusCode())).increment();
        if (event.resultingStatus() == DeliveryStatus.DEAD_LETTERED) {
            deadLettered.increment();
        }
    }

    static String statusClass(Integer statusCode) {
        if (statusCode == null) {
            return "network_error";
        }
        return (statusCode / 100) + "xx";
    }
}
