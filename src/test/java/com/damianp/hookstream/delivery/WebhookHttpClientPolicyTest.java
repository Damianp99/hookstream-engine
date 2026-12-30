package com.damianp.hookstream.delivery;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.domain.Event;
import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.security.WebhookTargetPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookHttpClientPolicyTest {

    private HttpServer server;
    private final AtomicInteger targetHits = new AtomicInteger();
    private final AtomicInteger redirectHits = new AtomicInteger();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/redirect", exchange -> {
            redirectHits.incrementAndGet();
            exchange.getResponseHeaders().add("Location", "/target");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/target", exchange -> {
            targetHits.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private WebhookHttpClient client(boolean allowPrivate) {
        HookstreamProperties properties = new HookstreamProperties(null,
                new HookstreamProperties.Http(Duration.ofSeconds(3), Duration.ofSeconds(5), true, allowPrivate));
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        return new WebhookHttpClient(properties, mapper, Clock.systemUTC(), new WebhookTargetPolicy(properties));
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private static WebhookEndpoint endpoint(String url) {
        return new WebhookEndpoint(url, "secret", Set.of("*"), null, Instant.now());
    }

    private static Event event() {
        return new Event("order.paid", "{\"id\":1}", null, Instant.now());
    }

    @Test
    void blockedTargetIsNotCalledAndReportedAsPermanentFailure() {
        WebhookResponse response = client(false).send(endpoint(url("/target")), event(), UUID.randomUUID());

        assertThat(targetHits.get()).isZero();
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.successful()).isFalse();
        assertThat(response.error()).startsWith("Blocked target");
    }

    @Test
    void redirectIsNotFollowed() {
        WebhookResponse response = client(true).send(endpoint(url("/redirect")), event(), UUID.randomUUID());

        assertThat(redirectHits.get()).isEqualTo(1);
        assertThat(targetHits.get()).isZero();
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.successful()).isFalse();
    }

    @Test
    void allowedTargetIsDelivered() {
        WebhookResponse response = client(true).send(endpoint(url("/target")), event(), UUID.randomUUID());

        assertThat(targetHits.get()).isEqualTo(1);
        assertThat(response.successful()).isTrue();
    }
}
