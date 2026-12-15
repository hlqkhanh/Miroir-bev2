package com.miroir.application.shared;

/** Shared admission for expensive public authentication commands. */
public interface AuthRateLimiter {
    enum Action { LOGIN, RESET_REQUEST, RESET_CODE }

    record Decision(boolean allowed, long retryAfterSeconds) {}

    Decision acquire(Action action, String normalizedSubject);

    final class Unavailable extends RuntimeException {
        public Unavailable() {
            super("Authentication is temporarily unavailable. Please try again shortly.");
        }
    }
}
