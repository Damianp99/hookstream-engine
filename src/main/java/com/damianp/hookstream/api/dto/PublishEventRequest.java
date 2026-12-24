package com.damianp.hookstream.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PublishEventRequest(
        @NotBlank
        @Size(max = 128)
        String type,
        @NotNull
        JsonNode data
) {
}
