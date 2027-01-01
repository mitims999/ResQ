package com.example.resq.job;

/** Fixed public messages only; storage causes remain internal. */
public final class JobExceptions {
    private JobExceptions() { }

    public static final class InvalidRequest extends RuntimeException {
        public InvalidRequest(String safeMessage) { super(safeMessage); }
    }

    public static final class NotFound extends RuntimeException {
        public NotFound() { super("Job was not found"); }
    }

    public static final class Conflict extends RuntimeException {
        public Conflict() { super("Idempotency key was already used for a different request"); }
    }

    public static final class Unavailable extends RuntimeException {
        public Unavailable(Throwable cause) { super("Job storage is temporarily unavailable", cause); }
    }
}
