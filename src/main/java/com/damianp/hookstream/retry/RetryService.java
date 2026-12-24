package com.damianp.hookstream.retry;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.messaging.DeadLetterPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class RetryService {

    private final RetryProperties properties;
    private final BackoffPolicy backoff;
    private final DeadLetterPublisher deadLetterPublisher;

    public RetryService(RetryProperties properties, DeadLetterPublisher deadLetterPublisher) {
        this.properties = properties;
        this.backoff = BackoffPolicy.from(properties);
        this.deadLetterPublisher = deadLetterPublisher;
    }

    public void onFailure(Delivery delivery, Integer statusCode, String error, Instant now) {
        boolean exhausted = delivery.getAttemptCount() >= properties.maxAttempts();
        if (exhausted || !isRetryable(statusCode)) {
            delivery.markDeadLettered(statusCode, error, now);
            afterCommit(() -> deadLetterPublisher.publish(delivery.getId(), delivery.getEndpointId(),
                    delivery.getAttemptCount(), statusCode, error));
            return;
        }
        Instant next = now.plus(backoff.delayFor(delivery.getAttemptCount(), ThreadLocalRandom.current().nextDouble()));
        delivery.scheduleRetry(statusCode, error, next, now);
    }

    /**
     * Network errors, timeouts, 5xx, 408 and 429 are transient. Other 4xx responses mean the
     * receiver rejected the request and will keep rejecting it, so retrying only adds load.
     */
    public static boolean isRetryable(Integer statusCode) {
        if (statusCode == null) {
            return true;
        }
        return statusCode >= 500 || statusCode == 408 || statusCode == 429;
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
