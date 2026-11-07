package com.example.resq.retry;

import java.time.Duration;
import java.util.Optional;

import com.example.resq.job.JobStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RetryPolicyTests {

    @Test
    void usesExponentialBackoffAndCapsAtConfiguredMaximum() {
        RetryPolicy policy = new RetryPolicy(7, Duration.ofMillis(250), Duration.ofMillis(1500));
        long[] expectedMillis = {250, 500, 1000, 1500, 1500, 1500};
        for (int attempt = 1; attempt <= expectedMillis.length; attempt++) {
            assertEquals(Optional.of(Duration.ofMillis(expectedMillis[attempt - 1])),
                    policy.retryDelayAfterFailure(attempt, true));
        }
        assertTrue(policy.retryDelayAfterFailure(7, true).isEmpty());
    }

    @Test
    void threeTotalAttemptsProduceTwoRetriesThenDead() {
        RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(30));
        JobStatus status = JobStatus.PENDING;
        for (int attempt = 1; attempt <= 3; attempt++) {
            status = status.transitionTo(JobStatus.PROCESSING);
            Optional<Duration> delay = policy.retryDelayAfterFailure(attempt, true);
            if (attempt < 3) {
                assertEquals(Optional.of(Duration.ofSeconds(attempt)), delay);
                status = status.transitionTo(JobStatus.RETRY_WAIT);
            } else {
                assertTrue(delay.isEmpty());
                status = status.transitionTo(JobStatus.DEAD);
            }
        }
        assertEquals(JobStatus.DEAD, status);
    }

    @Test
    void oneAttemptAllowsNoRetries() {
        RetryPolicy policy = new RetryPolicy(1, Duration.ofSeconds(1), Duration.ofSeconds(1));
        assertTrue(policy.retryDelayAfterFailure(1, true).isEmpty());
    }

    @Test
    void permanentFailuresDoNotRetryEvenWithBudgetRemaining() {
        RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(10));
        assertTrue(policy.retryDelayAfterFailure(1, false).isEmpty());
        assertTrue(policy.retryDelayAfterFailure(3, false).isEmpty());
    }

    @Test
    void capsHugeAttemptNumbersWithoutOverflowOrLinearWork() {
        RetryPolicy policy = new RetryPolicy(Integer.MAX_VALUE,
                Duration.ofSeconds(Long.MAX_VALUE / 2 + 1), Duration.ofSeconds(Long.MAX_VALUE));
        assertEquals(Optional.of(Duration.ofSeconds(Long.MAX_VALUE)),
                policy.retryDelayAfterFailure(Integer.MAX_VALUE - 1, true));
    }

    @Test
    void rejectsInvalidConfiguration() {
        Duration second = Duration.ofSeconds(1);
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(0, second, second));
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(-1, second, second));
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(3, Duration.ZERO, second));
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(3, second.negated(), second));
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(3, second, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new RetryPolicy(3, second, second.negated()));
        assertThrows(IllegalArgumentException.class,
                () -> new RetryPolicy(3, second, Duration.ofMillis(500)));
        assertThrows(NullPointerException.class, () -> new RetryPolicy(3, null, second));
        assertThrows(NullPointerException.class, () -> new RetryPolicy(3, second, null));
    }

    @Test
    void rejectsCountsThatCannotRepresentAFailureWithinTheBudget() {
        RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(10));
        for (int count : new int[]{-1, 0, 4}) {
            assertThrows(IllegalArgumentException.class, () -> policy.retryDelayAfterFailure(count, true));
            assertThrows(IllegalArgumentException.class, () -> policy.retryDelayAfterFailure(count, false));
        }
    }

    @Test
    void equalBaseAndMaximumDelayStayConstantUntilExhaustion() {
        Duration delay = Duration.ofSeconds(2);
        RetryPolicy policy = new RetryPolicy(4, delay, delay);
        for (int attempt = 1; attempt < 4; attempt++) {
            assertEquals(Optional.of(delay), policy.retryDelayAfterFailure(attempt, true));
        }
        assertTrue(policy.retryDelayAfterFailure(4, true).isEmpty());
    }

    @Test
    void preservesNanosecondPrecisionAndCapsAtAnOddNumberOfNanos() {
        RetryPolicy policy = new RetryPolicy(6, Duration.ofNanos(1), Duration.ofNanos(7));
        long[] expectedNanos = {1, 2, 4, 7, 7};
        for (int attempt = 1; attempt <= expectedNanos.length; attempt++) {
            assertEquals(Optional.of(Duration.ofNanos(expectedNanos[attempt - 1])),
                    policy.retryDelayAfterFailure(attempt, true));
        }
        assertTrue(policy.retryDelayAfterFailure(6, true).isEmpty());
    }

    @Test
    void exactDoublingBoundaryReturnsTheCapAndThenStaysThere() {
        RetryPolicy policy = new RetryPolicy(4, Duration.ofSeconds(1), Duration.ofSeconds(2));
        assertEquals(Optional.of(Duration.ofSeconds(1)), policy.retryDelayAfterFailure(1, true));
        assertEquals(Optional.of(Duration.ofSeconds(2)), policy.retryDelayAfterFailure(2, true));
        assertEquals(Optional.of(Duration.ofSeconds(2)), policy.retryDelayAfterFailure(3, true));
    }

    @Test
    void largestRepresentableDurationCanBeUsedWithoutOverflow() {
        Duration maximum = Duration.ofSeconds(Long.MAX_VALUE, 999_999_999);
        RetryPolicy policy = new RetryPolicy(3, maximum, maximum);
        assertEquals(Optional.of(maximum), policy.retryDelayAfterFailure(1, true));
        assertEquals(Optional.of(maximum), policy.retryDelayAfterFailure(2, true));
        assertTrue(policy.retryDelayAfterFailure(3, true).isEmpty());
    }

    @Test
    void integerBoundaryCountsStillEnforceTheAttemptBudget() {
        RetryPolicy policy = new RetryPolicy(Integer.MAX_VALUE,
                Duration.ofNanos(1), Duration.ofNanos(1));
        assertEquals(Optional.of(Duration.ofNanos(1)),
                policy.retryDelayAfterFailure(Integer.MAX_VALUE - 1, true));
        assertTrue(policy.retryDelayAfterFailure(Integer.MAX_VALUE, true).isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> policy.retryDelayAfterFailure(Integer.MIN_VALUE, true));
    }
}
