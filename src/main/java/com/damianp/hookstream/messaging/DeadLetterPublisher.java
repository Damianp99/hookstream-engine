package com.damianp.hookstream.messaging;

import com.damianp.hookstream.config.HookstreamProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class DeadLetterPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final HookstreamProperties properties;
    private final ObjectMapper objectMapper;

    public DeadLetterPublisher(KafkaTemplate<String, String> kafkaTemplate, HookstreamProperties properties,
                               ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public void publish(UUID deliveryId, UUID endpointId, int attempts, Integer statusCode, String error) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("delivery_id", deliveryId.toString());
        node.put("endpoint_id", endpointId.toString());
        node.put("attempts", attempts);
        if (statusCode != null) {
            node.put("last_status_code", statusCode);
        }
        node.put("last_error", error);
        try {
            kafkaTemplate.send(properties.topics().deadLetter(), deliveryId.toString(),
                    objectMapper.writeValueAsString(node));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
