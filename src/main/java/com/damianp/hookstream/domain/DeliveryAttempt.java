package com.damianp.hookstream.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_attempts")
public class DeliveryAttempt {

    @Id
    private UUID id;

    @Column(name = "delivery_id", nullable = false)
    private UUID deliveryId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "status_code")
    private Integer statusCode;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(nullable = false)
    private boolean success;

    @Column(length = 1024)
    private String error;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected DeliveryAttempt() {
    }

    public DeliveryAttempt(UUID deliveryId, int attemptNumber, Integer statusCode, long durationMs,
                           boolean success, String error, Instant attemptedAt) {
        this.id = UUID.randomUUID();
        this.deliveryId = deliveryId;
        this.attemptNumber = attemptNumber;
        this.statusCode = statusCode;
        this.durationMs = durationMs;
        this.success = success;
        this.error = error != null && error.length() > 1024 ? error.substring(0, 1024) : error;
        this.attemptedAt = attemptedAt;
    }

    public UUID getId() { return id; }
    public UUID getDeliveryId() { return deliveryId; }
    public int getAttemptNumber() { return attemptNumber; }
    public Integer getStatusCode() { return statusCode; }
    public long getDurationMs() { return durationMs; }
    public boolean isSuccess() { return success; }
    public String getError() { return error; }
    public Instant getAttemptedAt() { return attemptedAt; }
}
