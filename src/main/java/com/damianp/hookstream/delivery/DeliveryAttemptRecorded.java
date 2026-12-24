package com.damianp.hookstream.delivery;

import com.damianp.hookstream.domain.DeliveryStatus;

import java.util.UUID;

public record DeliveryAttemptRecorded(UUID deliveryId, UUID endpointId, boolean success, Integer statusCode,
                                      long durationMs, DeliveryStatus resultingStatus) {
}
