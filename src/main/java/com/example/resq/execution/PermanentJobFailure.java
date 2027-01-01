package com.example.resq.execution;

/** Handler-independent explicit signal that repeating the same work will not help. */
public class PermanentJobFailure extends RuntimeException {
    public PermanentJobFailure(String message) { super(message); }
}
