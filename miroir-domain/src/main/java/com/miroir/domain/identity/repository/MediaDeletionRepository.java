package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.*;
import java.time.Instant;
import java.util.List;

public interface MediaDeletionRepository {
    void enqueue(MediaDeletionJob job);

    List<MediaDeletionJob> due(Instant now, int limit);

    boolean claim(MediaDeletionJob job, Instant now);

    boolean ownsLease(MediaDeletionJob job, Instant now);

    boolean hasRetainedReference(MediaAsset asset);

    boolean saveOutcome(MediaDeletionJob job);
}
