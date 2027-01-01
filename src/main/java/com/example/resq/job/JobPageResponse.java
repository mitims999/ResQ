package com.example.resq.job;

import java.util.List;

public record JobPageResponse(List<JobResponse> items, int page, int size, long totalItems, int totalPages) {
    public JobPageResponse { items = List.copyOf(items); }
}
