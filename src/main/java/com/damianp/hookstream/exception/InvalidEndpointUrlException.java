package com.damianp.hookstream.exception;

public class InvalidEndpointUrlException extends RuntimeException {

    private final boolean transientFailure;

    public InvalidEndpointUrlException(String message) {
        this(message, false);
    }

    private InvalidEndpointUrlException(String message, boolean transientFailure) {
        super(message);
        this.transientFailure = transientFailure;
    }

    /** DNS lookup failed. The host may resolve again later, so a delivery attempt can be retried. */
    public static InvalidEndpointUrlException unresolved(String message) {
        return new InvalidEndpointUrlException(message, true);
    }

    public boolean isTransientFailure() {
        return transientFailure;
    }
}
