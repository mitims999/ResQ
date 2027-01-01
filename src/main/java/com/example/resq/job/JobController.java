package com.example.resq.job;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobController {
    private final JobSubmissionService submissions;
    private final JobQueryService queries;

    public JobController(JobSubmissionService submissions, JobQueryService queries) {
        this.submissions = submissions;
        this.queries = queries;
    }

    @PostMapping
    public ResponseEntity<JobResponse> submit(@Valid @RequestBody JobRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        JobResponse response = submissions.submit(request, key);
        return ResponseEntity.accepted().location(URI.create("/api/v1/jobs/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable("id") UUID id) { return queries.get(id); }

    @GetMapping
    public JobPageResponse list(@RequestParam(name = "status", required = false) JobStatus status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return queries.list(status, page, size);
    }
}
