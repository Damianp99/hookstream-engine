package com.damianp.hookstream.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "deliveries")
public class Delivery {

    private static final int MAX_ERROR_LENGTH = 1024;

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "endpoint_id", nullable = false)
    private UUID endpointId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DeliveryStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_status_code")
    private Integer lastStatusCode;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Delivery() {
    }

    public Delivery(UUID eventId, UUID endpointId, Instant now) {
        this.id = UUID.randomUUID();
        this.eventId = eventId;
        this.endpointId = endpointId;
        this.status = DeliveryStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public int registerAttempt(Instant now) {
        this.attemptCount++;
        this.updatedAt = now;
        return attemptCount;
    }

    public void markDelivered(int statusCode, Instant now) {
        this.status = DeliveryStatus.DELIVERED;
        this.lastStatusCode = statusCode;
        this.lastError = null;
        this.nextAttemptAt = null;
        this.updatedAt = now;
    }

    public void markFailed(Integer statusCode, String error, Instant now) {
        this.status = DeliveryStatus.FAILED;
        recordFailure(statusCode, error, now);
        this.nextAttemptAt = null;
    }

    public void scheduleRetry(Integer statusCode, String error, Instant nextAttemptAt, Instant now) {
        this.status = DeliveryStatus.RETRY_SCHEDULED;
        recordFailure(statusCode, error, now);
        this.nextAttemptAt = nextAttemptAt;
    }

    public void markDeadLettered(Integer statusCode, String error, Instant now) {
        this.status = DeliveryStatus.DEAD_LETTERED;
        recordFailure(statusCode, error, now);
        this.nextAttemptAt = null;
    }

    public void markQueued(Instant now) {
        this.status = DeliveryStatus.PENDING;
        this.nextAttemptAt = null;
        this.updatedAt = now;
    }

    /** Marks a stale PENDING delivery as re-enqueued so it is not picked up again before the next threshold. */
    public void markRequeued(Instant now) {
        this.updatedAt = now;
    }

    public void resetForReplay(Instant now) {
        this.status = DeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.nextAttemptAt = null;
        this.updatedAt = now;
    }

    public boolean isTerminal() {
        return status == DeliveryStatus.DELIVERED
                || status == DeliveryStatus.FAILED
                || status == DeliveryStatus.DEAD_LETTERED;
    }

    private void recordFailure(Integer statusCode, String error, Instant now) {
        this.lastStatusCode = statusCode;
        this.lastError = truncate(error);
        this.updatedAt = now;
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_ERROR_LENGTH);
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public UUID getEndpointId() { return endpointId; }
    public DeliveryStatus getStatus() { return status; }
    public int getAttemptCount() { return attemptCount; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Integer getLastStatusCode() { return lastStatusCode; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
