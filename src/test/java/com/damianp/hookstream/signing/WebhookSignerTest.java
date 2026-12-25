package com.damianp.hookstream.signing;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignerTest {

    private static final String SECRET = "whsec_test";
    private static final String BODY = "{\"id\":\"evt_1\",\"type\":\"order.paid\"}";
    private static final Instant NOW = Instant.parse("2026-12-24T18:00:00Z");
    private static final Duration TOLERANCE = Duration.ofMinutes(5);

    @Test
    void signatureHasTimestampAndHexDigest() {
        String header = WebhookSigner.sign(SECRET, NOW.getEpochSecond(), BODY);

        assertThat(header).startsWith("t=" + NOW.getEpochSecond() + ",v1=");
        assertThat(header.substring(header.indexOf("v1=") + 3)).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void validSignatureIsAccepted() {
        String header = WebhookSigner.sign(SECRET, NOW.getEpochSecond(), BODY);

        assertThat(WebhookSigner.verify(SECRET, header, BODY, NOW.plusSeconds(30), TOLERANCE)).isTrue();
    }

    @Test
    void tamperedBodyIsRejected() {
        String header = WebhookSigner.sign(SECRET, NOW.getEpochSecond(), BODY);

        assertThat(WebhookSigner.verify(SECRET, header, BODY.replace("paid", "refunded"), NOW, TOLERANCE)).isFalse();
    }

    @Test
    void wrongSecretIsRejected() {
        String header = WebhookSigner.sign(SECRET, NOW.getEpochSecond(), BODY);

        assertThat(WebhookSigner.verify("whsec_other", header, BODY, NOW, TOLERANCE)).isFalse();
    }

    @Test
    void oldTimestampIsRejectedToPreventReplay() {
        String header = WebhookSigner.sign(SECRET, NOW.getEpochSecond(), BODY);

        assertThat(WebhookSigner.verify(SECRET, header, BODY, NOW.plus(Duration.ofMinutes(6)), TOLERANCE)).isFalse();
    }

    @Test
    void malformedHeaderIsRejected() {
        assertThat(WebhookSigner.verify(SECRET, "garbage", BODY, NOW, TOLERANCE)).isFalse();
        assertThat(WebhookSigner.verify(SECRET, "t=abc,v1=00", BODY, NOW, TOLERANCE)).isFalse();
        assertThat(WebhookSigner.verify(SECRET, null, BODY, NOW, TOLERANCE)).isFalse();
    }
}
