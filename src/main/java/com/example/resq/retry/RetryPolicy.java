package com.example.resq.retry;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** Pure policy: maxAttempts counts the first execution; no scheduling or side effects. */
public record RetryPolicy(int maxAttempts, Duration baseDelay, Duration maxDelay) {

    public RetryPolicy {
        Objects.requireNonNull(baseDelay, "baseDelay must not be null");
        Objects.requireNonNull(maxDelay, "maxDelay must not be null");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        if (baseDelay.isNegative() || baseDelay.isZero()) {
            throw new IllegalArgumentException("baseDelay must be positive");
        }
        if (maxDelay.compareTo(baseDelay) < 0) {
            throw new IllegalArgumentException("maxDelay must be at least baseDelay");
        }
    }

    /**
     * Called after a failed execution. attemptsStarted includes that execution.
     * Empty means DEAD: permanent failure or exhausted budget. Otherwise RETRY_WAIT.
     * Failure classification is supplied by the caller, not inferred from exceptions.
     */
    public Optional<Duration> retryDelayAfterFailure(int attemptsStarted, boolean transientFailure) {
        if (attemptsStarted < 1 || attemptsStarted > maxAttempts) {
            throw new IllegalArgumentException("attemptsStarted must be between 1 and maxAttempts");
        }
        if (!transientFailure || attemptsStarted == maxAttempts) {
            return Optional.empty();
        }

        Duration delay = baseDelay;
        for (int attempt = 1; attempt < attemptsStarted; attempt++) {
            // Compare before doubling: avoids overflow even for very large Duration values.
            if (delay.compareTo(maxDelay.minus(delay)) >= 0) {
                return Optional.of(maxDelay);
            }
            delay = delay.multipliedBy(2);
        }
        return Optional.of(delay);
    }
}
