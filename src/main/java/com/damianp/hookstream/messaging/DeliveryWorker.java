package com.damianp.hookstream.messaging;

import com.damianp.hookstream.delivery.DeliveryDispatcher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class DeliveryWorker {

    private final DeliveryDispatcher dispatcher;

    public DeliveryWorker(DeliveryDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @KafkaListener(topics = "${hookstream.topics.deliveries}", concurrency = "3")
    public void onDeliveryJob(String deliveryId) {
        dispatcher.dispatch(UUID.fromString(deliveryId));
    }
}
