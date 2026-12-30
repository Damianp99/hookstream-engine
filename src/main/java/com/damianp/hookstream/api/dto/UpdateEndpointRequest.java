package com.damianp.hookstream.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record UpdateEndpointRequest(
        @NotBlank
        @Pattern(regexp = "^https?://.+", message = "must be an http or https URL")
        @Size(max = 2048)
        String url,
        @NotEmpty
        Set<String> eventTypes,
        boolean active,
        @Size(max = 255)
        String description
) {
}
