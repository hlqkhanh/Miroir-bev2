package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.ResetChallenge;
import java.time.Instant;
import java.util.Optional;

public interface ResetChallengeRepository {
    record ResetAccount(String id, String email, String type) {}

    Optional<ResetAccount> activeAccount(String email, String type);

    Optional<ResetChallenge> latest(String email, String type, Instant now);

    void serializeAccount(ResetAccount account, Instant now);

    void issue(ResetChallenge challenge, Instant now);

    void failedAttempt(ResetChallenge challenge, Instant now);

    boolean consume(ResetChallenge challenge, Instant now);

    void changePassword(ResetAccount account, String hash, Instant now);
}
