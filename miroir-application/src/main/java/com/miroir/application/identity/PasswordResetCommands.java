package com.miroir.application.identity;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.ResetChallenge;

import java.security.*;
import java.time.*;
import java.util.*;

public final class PasswordResetCommands {

    private final ResetMailPort mail;

    private final int ttl;

    public PasswordResetCommands(
            PasswordResetTransactions transactions, ResetMailPort mail, int ttl) {
        this.transactions = transactions;
        this.mail = mail;
        this.ttl = ttl;
    }

    public long request(String email, String type) {
        ApiFailure.require(!email.isBlank(), 400, "Email is required.");
        var outcome = transactions.issue(email, type);
        if (outcome.send()) mail.send(email, outcome.code(), type, ttl);
        return outcome.cooldown();
    }

    public void verify(String email, String type, String code) {
        check(email, type, code, null);
    }

    public void confirm(String email, String type, String code, String password) {
        DomainFailures.translate(
                () -> {
                    ResetChallenge.validatePassword(password);
                    return null;
                });
        check(email, type, code, password);
    }

    private void check(String email, String type, String code, String password) {
        DomainFailures.translate(
                () -> {
                    ResetChallenge.validateCode(code);
                    return null;
                });
        boolean valid = transactions.verify(email, type, code, password);
        ApiFailure.require(valid, 400, "The verification code is invalid or has expired.");
    }

    private final PasswordResetTransactions transactions;
}
