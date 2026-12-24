package com.damianp.hookstream.delivery;

public record WebhookResponse(Integer statusCode, long durationMs, String error) {

    public boolean successful() {
        return statusCode != null && statusCode >= 200 && statusCode < 300;
    }
}
