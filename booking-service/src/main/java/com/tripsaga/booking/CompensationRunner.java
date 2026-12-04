package com.tripsaga.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Runs one compensation call (release or refund) with a small, fixed retry.
 * Safe to retry because release and refund are idempotent on the other side.
 * Only transient errors (no response, 5xx) are retried; a 4xx will not change on retry.
 * Never throws: it returns whether the action succeeded, so the next compensation still runs.
 */
@Component
public class CompensationRunner {

    private static final Logger log = LoggerFactory.getLogger(CompensationRunner.class);

    private final int maxAttempts;
    private final long retryDelayMs;

    public CompensationRunner(@Value("${tripsaga.compensation.max-attempts:3}") int maxAttempts,
                              @Value("${tripsaga.compensation.retry-delay-ms:500}") long retryDelayMs) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryDelayMs = Math.max(0, retryDelayMs);
    }

    /** @return null on success, otherwise a description of the last error. */
    public String run(String action, Runnable call) {
        String lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                call.run();
                return null;
            } catch (RuntimeException e) {
                lastError = RemoteErrors.describe(e);
                log.warn("{} failed (attempt {}/{}): {}", action, attempt, maxAttempts, lastError);
                if (!RemoteErrors.isTransient(e)) {
                    break;
                }
                if (attempt < maxAttempts) {
                    pause();
                }
            }
        }
        return lastError;
    }

    private void pause() {
        if (retryDelayMs == 0) {
            return;
        }
        try {
            Thread.sleep(retryDelayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
