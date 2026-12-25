package com.damianp.hookstream.api.dto;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryStatus;

import java.time.Instant;
import java.util.UUID;

public record DeliveryResponse(
        UUID id,
        UUID eventId,
        UUID endpointId,
        DeliveryStatus status,
        int attemptCount,
        Instant nextAttemptAt,
        Integer lastStatusCode,
        String lastError,
        Instant createdAt,
        Instant updatedAt
) {

    public static DeliveryResponse from(Delivery d) {
        return new DeliveryResponse(d.getId(), d.getEventId(), d.getEndpointId(), d.getStatus(), d.getAttemptCount(),
                d.getNextAttemptAt(), d.getLastStatusCode(), d.getLastError(), d.getCreatedAt(), d.getUpdatedAt());
    }
}
