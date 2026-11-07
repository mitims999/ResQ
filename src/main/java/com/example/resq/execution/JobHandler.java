package com.example.resq.execution;

import com.example.resq.job.JobType;

/** One registered job implementation and the Java payload type it accepts. */
public interface JobHandler<P> {

    JobType jobType();

    Class<P> payloadType();

    /** Execute one attempt; scheduling, retries, and state changes belong to the caller. */
    String execute(P payload, int attemptNumber);
}
