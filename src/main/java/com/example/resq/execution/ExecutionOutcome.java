package com.example.resq.execution;

import java.util.Objects;

/** Internal result of one invocation. No raw exception/payload is used as an error summary. */
public record ExecutionOutcome(String result, FailureKind failure) {
    public ExecutionOutcome {
        if ((result == null) == (failure == null)) {
            throw new IllegalArgumentException("Exactly one result or failure is required");
        }
    }

    public static ExecutionOutcome success(String result) {
        return new ExecutionOutcome(Objects.requireNonNull(result), null);
    }

    public static ExecutionOutcome failed(FailureKind kind) {
        return new ExecutionOutcome(null, Objects.requireNonNull(kind));
    }

    public boolean succeeded() { return failure == null; }

    public String safeError() {
        if (succeeded()) { return null; }
        return switch (failure) {
            case TRANSIENT -> "Temporary job failure";
            case PERMANENT -> "Permanent job failure";
            case UNEXPECTED -> "Unexpected job failure";
        };
    }
}
