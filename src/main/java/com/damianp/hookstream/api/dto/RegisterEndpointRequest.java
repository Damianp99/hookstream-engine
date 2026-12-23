package com.damianp.hookstream.api.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record RegisterEndpointRequest(
        @Pattern(regexp = "^https?://.+", message = "must be an http or https URL")
        @Size(max = 2048)
        String url,
        @NotEmpty
        Set<String> eventTypes,
        @Size(max = 255)
        String description
) {
}
