package com.example.resq.execution;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/** Explicitly constructed only; reserves capacity before future database claiming. No waiting job queue. */
public final class BoundedJobExecutor implements AutoCloseable {
    private final Semaphore available;
    private final ThreadPoolExecutor executor;

    public BoundedJobExecutor(WorkerSettings settings) {
        int size = Objects.requireNonNull(settings).parallelism();
        available = new Semaphore(size);
        var defaults = Executors.defaultThreadFactory();
        executor = new ThreadPoolExecutor(size, size, 0, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), task -> {
                    Thread thread = defaults.newThread(task);
                    // Future callers own outcome persistence; never dump arbitrary task exception text.
                    thread.setUncaughtExceptionHandler((failedThread, failure) ->
                            Logger.getLogger(BoundedJobExecutor.class.getName()).warning("Execution task failed outside coordinator"));
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public Optional<Reservation> tryReserve() {
        if (executor.isShutdown() || !available.tryAcquire()) { return Optional.empty(); }
        if (executor.isShutdown()) { available.release(); return Optional.empty(); }
        return Optional.of(new Reservation());
    }

    public int availableCapacity() { return available.availablePermits(); }

    /** Graceful shutdown: submitted tasks finish; no forced interruption or new submissions. */
    @Override
    public void close() { executor.shutdown(); }

    public final class Reservation implements AutoCloseable {
        // 0 reserved, 1 dispatched, 2 released. Closing a running reservation never frees its slot early.
        private final AtomicInteger state = new AtomicInteger();

        public boolean dispatch(Runnable task) {
            Objects.requireNonNull(task);
            if (!state.compareAndSet(0, 1)) { throw new IllegalStateException("Reservation was already consumed"); }
            try {
                executor.execute(() -> {
                    try { task.run(); }
                    finally { releaseDispatched(); }
                });
                return true;
            } catch (RejectedExecutionException rejected) {
                releaseDispatched();
                return false;
            }
        }

        private void releaseDispatched() {
            if (state.compareAndSet(1, 2)) { available.release(); }
        }

        @Override
        public void close() {
            if (state.compareAndSet(0, 2)) { available.release(); }
        }
    }
}
