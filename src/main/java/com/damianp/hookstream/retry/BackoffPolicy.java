package com.damianp.hookstream.retry;

import java.time.Duration;

/**
 * Exponential backoff: delay(n) = min(initial * multiplier^(n-1), max), then spread by
 * +/- jitter so that many failing deliveries do not retry in lockstep.
 */
public final class BackoffPolicy {

    private final Duration initialDelay;
    private final double multiplier;
    private final Duration maxDelay;
    private final double jitter;

    public BackoffPolicy(Duration initialDelay, double multiplier, Duration maxDelay, double jitter) {
        if (multiplier < 1.0) {
            throw new IllegalArgumentException("multiplier must be >= 1");
        }
        if (jitter < 0.0 || jitter >= 1.0) {
            throw new IllegalArgumentException("jitter must be in [0, 1)");
        }
        this.initialDelay = initialDelay;
        this.multiplier = multiplier;
        this.maxDelay = maxDelay;
        this.jitter = jitter;
    }

    public static BackoffPolicy from(RetryProperties p) {
        return new BackoffPolicy(p.initialDelay(), p.multiplier(), p.maxDelay(), p.jitter());
    }

    /**
     * @param attempt     the attempt that just failed, starting at 1
     * @param randomUnit  a value in [0, 1) used for jitter
     */
    public Duration delayFor(int attempt, double randomUnit) {
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt must be >= 1");
        }
        double base = initialDelay.toMillis() * Math.pow(multiplier, attempt - 1);
        double capped = Math.min(base, maxDelay.toMillis());
        double factor = 1.0 + jitter * (2.0 * randomUnit - 1.0);
        long millis = Math.round(Math.min(capped * factor, maxDelay.toMillis()));
        return Duration.ofMillis(Math.max(millis, 0));
    }
}
