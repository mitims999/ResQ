package com.example.resq.execution;

import java.time.Duration;
import java.util.Objects;

/** Not auto-started or bound to a production scheduler in this batch. */
public record WorkerSettings(int parallelism, Duration leaseDuration, Duration renewalInterval,
                             Duration executionTimeout) {
    public WorkerSettings {
        if (parallelism < 1) { throw new IllegalArgumentException("parallelism must be positive"); }
        positive(leaseDuration);
        positive(renewalInterval);
        positive(executionTimeout);
        if (renewalInterval.compareTo(leaseDuration) >= 0) {
            throw new IllegalArgumentException("renewalInterval must be shorter than leaseDuration");
        }
    }

    private static void positive(Duration duration) {
        Objects.requireNonNull(duration);
        if (duration.isNegative() || duration.isZero()) { throw new IllegalArgumentException("Durations must be positive"); }
    }
}
