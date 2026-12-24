package com.damianp.hookstream.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EventResponse(UUID id, String type, Instant createdAt, List<UUID> deliveryIds, boolean duplicate) {
}
