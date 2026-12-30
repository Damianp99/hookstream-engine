package com.damianp.hookstream.delivery;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.domain.Event;
import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.exception.InvalidEndpointUrlException;
import com.damianp.hookstream.security.WebhookTargetPolicy;
import com.damianp.hookstream.signing.WebhookSigner;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.util.UUID;

@Component
public class WebhookHttpClient {

    private final HttpClient client;
    private final HookstreamProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final WebhookTargetPolicy targetPolicy;

    public WebhookHttpClient(HookstreamProperties properties, ObjectMapper objectMapper, Clock clock,
                             WebhookTargetPolicy targetPolicy) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.targetPolicy = targetPolicy;
        this.client = HttpClient.newBuilder()
                .connectTimeout(properties.http().connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public WebhookResponse send(WebhookEndpoint endpoint, Event event, UUID deliveryId) {
        long started = System.nanoTime();
        URI target;
        try {
            // Resolve and check again at delivery time: DNS may have changed since registration.
            target = targetPolicy.validateForDelivery(endpoint.getUrl());
        } catch (InvalidEndpointUrlException e) {
            // 400 is not retryable, so the delivery is dead-lettered instead of retried forever.
            if (e.isTransientFailure()) {
                return new WebhookResponse(null, elapsedMs(started), "Target check failed: " + e.getMessage());
            }
            return new WebhookResponse(BLOCKED_TARGET_STATUS, elapsedMs(started), "Blocked target: " + e.getMessage());
        }
        try {
            String body = envelope(event);
            long timestamp = clock.instant().getEpochSecond();
            HttpRequest request = HttpRequest.newBuilder(target)
                    .timeout(properties.http().requestTimeout())
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "HookStream/1.0")
                    .header("X-HookStream-Event", event.getType())
                    .header("X-HookStream-Delivery", deliveryId.toString())
                    .header(WebhookSigner.SIGNATURE_HEADER, WebhookSigner.sign(endpoint.getSecret(), timestamp, body))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long elapsed = elapsedMs(started);
            int code = response.statusCode();
            String error = code >= 200 && code < 300 ? null : "HTTP " + code + ": " + abbreviate(response.body());
            return new WebhookResponse(code, elapsed, error);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new WebhookResponse(null, elapsedMs(started), "interrupted");
        } catch (IOException | IllegalArgumentException e) {
            return new WebhookResponse(null, elapsedMs(started), e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    String envelope(Event event) throws JsonProcessingException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("id", event.getId().toString());
        root.put("type", event.getType());
        root.put("created_at", event.getCreatedAt().toString());
        root.set("data", objectMapper.readTree(event.getPayload()));
        return objectMapper.writeValueAsString(root);
    }

    static final int BLOCKED_TARGET_STATUS = 400;

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }

    private static String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() > 256 ? body.substring(0, 256) : body;
    }
}
