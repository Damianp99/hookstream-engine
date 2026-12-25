package com.damianp.hookstream.api.dto;

import com.damianp.hookstream.domain.DeliveryAttempt;

import java.time.Instant;

public record DeliveryAttemptResponse(int attemptNumber, Integer statusCode, long durationMs, boolean success,
                                      String error, Instant attemptedAt) {

    public static DeliveryAttemptResponse from(DeliveryAttempt a) {
        return new DeliveryAttemptResponse(a.getAttemptNumber(), a.getStatusCode(), a.getDurationMs(), a.isSuccess(),
                a.getError(), a.getAttemptedAt());
    }
}
