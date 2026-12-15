package com.miroir.application.identity.usecase;

import com.miroir.domain.identity.repository.MediaDeletionRepository;
import com.miroir.application.media.MediaPort;
import java.time.Instant;

public final class ProcessAccountMediaDeletionJobsUseCase {
    private final MediaDeletionRepository jobs;
    private final MediaPort media;

    public ProcessAccountMediaDeletionJobsUseCase(MediaDeletionRepository jobs, MediaPort media) {
        this.jobs = jobs;
        this.media = media;
    }

    public void execute() {
        var now = Instant.now();
        for (var job : jobs.due(now, 25)) {
            if (!job.claim(now) || !jobs.claim(job, now)) continue;
            try {
                if (jobs.hasRetainedReference(job.asset())) job.retain(now);
                else if (jobs.ownsLease(job, Instant.now())) {
                    media.delete(job.asset().publicId());
                    job.complete();
                } else continue;
            } catch (RuntimeException e) {
                job.retry(now);
            }
            jobs.saveOutcome(job);
        }
    }
}
