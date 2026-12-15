package com.miroir.application.catalog;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Durable execution metadata on the existing AI job, consumed only by the worker. */
public interface AiUpdateWorkPort {
    record Work(String jobId, List<String> productIds, String token) {}

    Optional<Work> claim(Instant now);

    boolean renew(Work work, Instant now);
}
