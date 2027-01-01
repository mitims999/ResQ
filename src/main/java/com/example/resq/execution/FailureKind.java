package com.example.resq.execution;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/** Only explicit handler signals are retryable. Never classify by arbitrary exception text. */
public enum FailureKind {
    TRANSIENT, PERMANENT, UNEXPECTED;

    public static FailureKind classify(Throwable failure) {
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        while ((failure instanceof CompletionException || failure instanceof ExecutionException)
                && failure.getCause() != null && seen.add(failure)) {
            failure = failure.getCause();
        }
        if (failure instanceof TransientJobFailure) { return TRANSIENT; }
        if (failure instanceof PermanentJobFailure) { return PERMANENT; }
        return UNEXPECTED;
    }
}
