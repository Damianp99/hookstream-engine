package com.damianp.hookstream.service;

import java.util.List;
import java.util.UUID;

public record DeliveriesCreated(UUID eventId, List<UUID> deliveryIds) {
}
