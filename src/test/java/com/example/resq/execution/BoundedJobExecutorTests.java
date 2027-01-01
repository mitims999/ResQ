package com.example.resq.execution;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BoundedJobExecutorTests {
    private WorkerSettings settings() {
        return new WorkerSettings(1, Duration.ofSeconds(30), Duration.ofSeconds(5), Duration.ofMinutes(1));
    }

    @Test
    void competingReservationsCannotExceedConfiguredCapacity() throws Exception {
        var settings = new WorkerSettings(2, Duration.ofSeconds(30), Duration.ofSeconds(5), Duration.ofMinutes(1));
        try (var executor = new BoundedJobExecutor(settings);
             var callers = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var reservations = new java.util.concurrent.ConcurrentLinkedQueue<BoundedJobExecutor.Reservation>();
            CountDownLatch start = new CountDownLatch(1), finished = new CountDownLatch(8);
            for (int i = 0; i < 8; i++) {
                callers.submit(() -> {
                    try { start.await(); executor.tryReserve().ifPresent(reservations::add); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                    finally { finished.countDown(); }
                });
            }
            start.countDown();
            assertTrue(finished.await(3, TimeUnit.SECONDS));
            assertEquals(2, reservations.size());
            assertEquals(0, executor.availableCapacity());
            reservations.forEach(BoundedJobExecutor.Reservation::close);
            assertEquals(2, executor.availableCapacity());
        }
    }

    @Test
    void reservedAndRunningSlotsCannotBeClaimedTwice() throws Exception {
        try (var executor = new BoundedJobExecutor(settings())) {
            var reservation = executor.tryReserve().orElseThrow();
            assertTrue(executor.tryReserve().isEmpty());
            CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
            try {
                assertTrue(reservation.dispatch(() -> {
                    started.countDown();
                    try { release.await(); }
                    catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
                }));
                assertTrue(started.await(3, TimeUnit.SECONDS));
                reservation.close();
                assertEquals(0, executor.availableCapacity());
                assertTrue(executor.tryReserve().isEmpty());
                assertThrows(IllegalStateException.class, () -> reservation.dispatch(() -> { }));
            } finally { release.countDown(); }
            awaitCapacity(executor);
        }
    }

    @Test
    void unusedReservationAndRejectedDispatchReleaseExactlyOnce() {
        try (var executor = new BoundedJobExecutor(settings())) {
            var unused = executor.tryReserve().orElseThrow();
            unused.close();
            unused.close();
            assertEquals(1, executor.availableCapacity());
            var reservation = executor.tryReserve().orElseThrow();
            executor.close();
            AtomicBoolean called = new AtomicBoolean();
            assertFalse(reservation.dispatch(() -> called.set(true)));
            assertFalse(called.get());
            reservation.close();
            assertEquals(1, executor.availableCapacity());
            assertTrue(executor.tryReserve().isEmpty());
        }
    }

    @Test
    void taskFailureStillReleasesCapacity() throws Exception {
        try (var executor = new BoundedJobExecutor(settings())) {
            CountDownLatch finished = new CountDownLatch(1);
            assertTrue(executor.tryReserve().orElseThrow().dispatch(() -> {
                // Exercise exceptional task unwinding without leaking an uncaught stack trace.
                try { throw new IllegalStateException("synthetic task failure"); }
                finally { finished.countDown(); }
            }));
            assertTrue(finished.await(3, TimeUnit.SECONDS));
            awaitCapacity(executor);
        }
    }

    private void awaitCapacity(BoundedJobExecutor executor) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (executor.availableCapacity() == 0 && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(1);
        }
        assertEquals(1, executor.availableCapacity());
    }
}
