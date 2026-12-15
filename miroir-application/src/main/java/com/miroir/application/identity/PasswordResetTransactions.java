package com.miroir.application.identity;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.ResetChallenge;
import com.miroir.domain.identity.repository.ResetChallengeRepository;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

public class PasswordResetTransactions {

    private final ResetChallengeRepository resets;

    private final SecurityPort security;

    private final int ttl;

    private final SecureRandom random = new SecureRandom();

    public PasswordResetTransactions(
            ResetChallengeRepository resets, SecurityPort security, int ttl) {
        this.resets = resets;
        this.security = security;
        this.ttl = ttl;
    }

    private String hash(String code) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Issued(long cooldown, String code, boolean send) {}

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Issued issue(String email, String type) {
        var account = resets.activeAccount(email, type).orElse(null);
        if (account == null) return new Issued(60, null, false);
        var now = Instant.now();
        resets.serializeAccount(account, now);
        var previous = resets.latest(email, type, now);
        if (previous.isPresent() && previous.get().cooldown(now) > 0)
            return new Issued(previous.get().cooldown(now), null, false);
        String code = String.valueOf(100000 + random.nextInt(900000));
        resets.issue(
                new ResetChallenge(
                        new ResetChallenge.State(
                                UUID.randomUUID().toString(),
                                email,
                                type,
                                hash(code),
                                0,
                                now.plusSeconds(ttl * 60L),
                                now,
                                null)),
                now);
        return new Issued(60, code, true);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public boolean verify(String email, String type, String code, String password) {
        var now = Instant.now();
        var challenge = resets.latest(email, type, now).orElse(null);
        if (challenge == null) return false;
        if (!challenge.accepts(hash(code), now)) {
            resets.failedAttempt(challenge, now);
            return false;
        }
        if (password == null) return true;
        var account = resets.activeAccount(email, type).orElse(null);
        if (account == null) return false;
        if (!resets.consume(challenge, now)) return false;
        resets.changePassword(account, security.hash(password), now);
        return true;
    }
}
