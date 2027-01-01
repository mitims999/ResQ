package com.example.resq.execution;

/** Handler-independent explicit signal that another attempt may help. */
public class TransientJobFailure extends RuntimeException {
    public TransientJobFailure(String message) { super(message); }
}
