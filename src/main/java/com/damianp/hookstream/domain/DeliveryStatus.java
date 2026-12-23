package com.damianp.hookstream.domain;

public enum DeliveryStatus {
    PENDING,
    DELIVERED,
    RETRY_SCHEDULED,
    FAILED,
    DEAD_LETTERED
}
