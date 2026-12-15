package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.*;
import java.util.Objects;

public final class ResetChallenge {
    public record State(
            String id,
            String email,
            String accountType,
            String hash,
            long attempts,
            Instant expiresAt,
            Instant createdAt,
            Instant usedAt) {}

    private final State state;

    public ResetChallenge(State state) {
        this.state = state;
    }

    public static void validateCode(String code) {
        require(code.matches("\\d{6}"), Kind.INVALID_INPUT, "Enter the 6-digit verification code.");
    }

    public static void validatePassword(String password) {
        require(
                password.length() >= 6,
                Kind.INVALID_INPUT,
                "Password must be at least 6 characters.");
    }

    public long cooldown(Instant now) {
        long elapsed = (now.toEpochMilli() - state.createdAt().toEpochMilli()) / 1000;
        return elapsed < 60 ? 60 - elapsed : 0;
    }

    public boolean accepts(String hash, Instant now) {
        return state.usedAt() == null
                && state.expiresAt() != null
                && state.expiresAt().isAfter(now)
                && state.attempts() < 5
                && Objects.equals(state.hash(), hash);
    }

    public State state() {
        return state;
    }
}
