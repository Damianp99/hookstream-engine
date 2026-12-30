package com.damianp.hookstream;

import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.repository.DeliveryAttemptRepository;
import com.damianp.hookstream.repository.DeliveryRepository;
import com.damianp.hookstream.signing.WebhookSigner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "hookstream.retry.max-attempts=3",
        "hookstream.retry.initial-delay=PT0.2S",
        "hookstream.retry.max-delay=PT1S",
        "hookstream.retry.poll-interval=PT0.2S",
        "hookstream.http.allow-http=true",
        "hookstream.http.allow-private-targets=true",
        "hookstream.recovery.pending-stale-after=PT10M"
})
class DeliveryFlowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka-native:3.8.0");

    static HttpServer receiver;
    static final AtomicInteger failuresBeforeSuccess = new AtomicInteger();
    static final AtomicInteger statusOnFailure = new AtomicInteger(500);
    static final List<Map<String, String>> received = new CopyOnWriteArrayList<>();

    @Autowired
    TestRestTemplate rest;

    @Autowired
    DeliveryRepository deliveryRepository;

    @Autowired
    DeliveryAttemptRepository attemptRepository;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeAll
    static void startReceiver() throws IOException {
        receiver = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        receiver.createContext("/hook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(Map.of(
                    "body", body,
                    "signature", exchange.getRequestHeaders().getFirst(WebhookSigner.SIGNATURE_HEADER)));
            int status = failuresBeforeSuccess.getAndDecrement() > 0 ? statusOnFailure.get() : 200;
            byte[] reply = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, reply.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(reply);
            }
        });
        receiver.start();
    }

    @AfterAll
    static void stopReceiver() {
        receiver.stop(0);
    }

    @BeforeEach
    void reset() {
        received.clear();
        failuresBeforeSuccess.set(0);
        statusOnFailure.set(500);
    }

    private String receiverUrl() {
        return "http://localhost:" + receiver.getAddress().getPort() + "/hook";
    }

    private JsonNode registerEndpoint(String eventType) {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/v1/endpoints",
                Map.of("url", receiverUrl(), "eventTypes", Set.of(eventType)), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private UUID publish(String type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/v1/events",
                new HttpEntity<>(Map.of("type", type, "data", Map.of("orderId", "ord_42", "amount", 1999)), headers),
                JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        return UUID.fromString(response.getBody().get("deliveryIds").get(0).asText());
    }

    @Test
    void deliversSignedPayloadToSubscribedEndpoint() {
        JsonNode endpoint = registerEndpoint("order.paid");
        String secret = endpoint.get("secret").asText();

        UUID deliveryId = publish("order.paid");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryRepository.findById(deliveryId).orElseThrow().getStatus())
                        .isEqualTo(DeliveryStatus.DELIVERED));
        Map<String, String> request = received.get(0);
        assertThat(WebhookSigner.verify(secret, request.get("signature"), request.get("body"),
                Instant.now(), Duration.ofMinutes(5))).isTrue();
        assertThat(request.get("body")).contains("\"type\":\"order.paid\"").contains("ord_42");
    }

    @Test
    void retriesTransientFailuresUntilSuccess() {
        registerEndpoint("invoice.created");
        failuresBeforeSuccess.set(2);

        UUID deliveryId = publish("invoice.created");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryRepository.findById(deliveryId).orElseThrow().getStatus())
                        .isEqualTo(DeliveryStatus.DELIVERED));
        assertThat(attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId))
                .extracting(a -> a.getStatusCode())
                .containsExactly(500, 500, 200);
    }

    @Test
    void exhaustedDeliveryIsDeadLetteredAndCanBeReplayed() {
        registerEndpoint("payout.failed");
        failuresBeforeSuccess.set(3);

        UUID deliveryId = publish("payout.failed");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryRepository.findById(deliveryId).orElseThrow().getStatus())
                        .isEqualTo(DeliveryStatus.DEAD_LETTERED));

        ResponseEntity<JsonNode> replay = rest.postForEntity("/api/v1/deliveries/" + deliveryId + "/replay", null,
                JsonNode.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryRepository.findById(deliveryId).orElseThrow().getStatus())
                        .isEqualTo(DeliveryStatus.DELIVERED));
    }

    @Test
    void permanentClientErrorIsDeadLetteredWithoutRetry() {
        registerEndpoint("customer.deleted");
        statusOnFailure.set(410);
        failuresBeforeSuccess.set(1);

        UUID deliveryId = publish("customer.deleted");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(deliveryRepository.findById(deliveryId).orElseThrow().getStatus())
                        .isEqualTo(DeliveryStatus.DEAD_LETTERED));
        assertThat(attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId)).hasSize(1);
    }

    @Test
    void replayOfUnknownDeliveryReturnsNotFound() {
        ResponseEntity<JsonNode> missing = rest.postForEntity("/api/v1/deliveries/" + UUID.randomUUID() + "/replay",
                null, JsonNode.class);

        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody().get("type").asText()).endsWith("/not-found");
    }

    @Test
    void invalidEndpointRequestReturnsValidationProblem() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/v1/endpoints",
                Map.of("url", "not-a-url", "eventTypes", Set.of()), JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("errors").has("url")).isTrue();
        assertThat(response.getBody().get("errors").has("eventTypes")).isTrue();
    }
}
