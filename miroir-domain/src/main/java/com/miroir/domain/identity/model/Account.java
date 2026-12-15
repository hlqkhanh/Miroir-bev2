package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;

public final class Account {
    public record State(
            String id,
            String role,
            String email,
            String name,
            String passwordHash,
            String status,
            boolean profileCompleted,
            boolean profileSkipped,
            Instant createdAt,
            Instant updatedAt) {}

    private final State original;
    private final boolean isNew;
    private boolean completed, skipped, profileChanged, completedChanged;
    private Instant updatedAt;
    private String provisionedName, provisionedHash;
    private boolean adminProvisioned;

    public Account(State state, boolean isNew) {
        original = state;
        this.isNew = isNew;
        completed = state.profileCompleted();
        skipped = state.profileSkipped();
        updatedAt = state.updatedAt();
    }

    public static void validateRegistration(
            String role, String email, String name, String password) {
        require(
                !email.isBlank() && !name.isBlank() && !password.isBlank(),
                Kind.INVALID_INPUT,
                "email, password, and name are required.");
        int minimum = "shop".equals(role) ? 8 : 6;
        require(
                password.length() >= minimum,
                Kind.INVALID_INPUT,
                "Password must be at least " + minimum + " characters.");
    }

    public static Account register(
            String id, String role, String email, String name, String hash, Instant now) {
        return new Account(
                new State(
                        id,
                        role,
                        email,
                        name,
                        hash,
                        "shop".equals(role) ? "pending" : "active",
                        false,
                        false,
                        now,
                        now),
                true);
    }

    public void requireLoginActive() {
        require(
                "active".equals(original.status()),
                Kind.FORBIDDEN,
                "user".equals(original.role())
                        ? "This user account is not active."
                        : "admin".equals(original.role())
                                ? "This admin account is not active."
                                : "pending".equals(original.status())
                                        ? "This shop owner account is pending admin approval."
                                        : "This shop owner account is not active.");
    }

    public void completeProfile(boolean skip, Instant now) {
        require(
                "user".equals(original.role()),
                Kind.INVALID_INPUT,
                "Only customer accounts have a customer profile.");
        skipped = skip;
        if (!skip) {
            completed = true;
            completedChanged = true;
        }
        updatedAt = now;
        profileChanged = true;
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public String role() {
        return original.role();
    }

    public boolean isNew() {
        return isNew;
    }

    public boolean completed() {
        return completed;
    }

    public boolean skipped() {
        return skipped;
    }

    public boolean completedChanged() {
        return completedChanged;
    }

    public boolean profileChanged() {
        return profileChanged;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public AccountClosure requestDeletion() {
        return new AccountClosure(id(), role(), original.email());
    }

    public static void validateAdminProvisioning(String email, String password) {
        require(
                !email.isEmpty() && password != null && !password.isEmpty(),
                Kind.INVALID_INPUT,
                "ADMIN_EMAIL and ADMIN_PASSWORD are required.");
        require(
                password.length() >= 8,
                Kind.INVALID_INPUT,
                "ADMIN_PASSWORD must be at least 8 characters.");
    }

    public void provisionAdmin(String name, String hash, Instant now) {
        require(
                "admin".equals(role()),
                Kind.INVALID_INPUT,
                "Only administrator accounts can be provisioned as admin.");
        provisionedName = name;
        provisionedHash = hash;
        updatedAt = now;
        adminProvisioned = true;
    }

    public boolean adminProvisioned() {
        return adminProvisioned;
    }

    public String provisionedName() {
        return provisionedName;
    }

    public String provisionedHash() {
        return provisionedHash;
    }

    private String changedStatus;

    public static void validateOwnerStatus(String status) {
        require(
                java.util.List.of("active", "pending", "rejected", "inactive").contains(status),
                Kind.INVALID_INPUT,
                "Invalid shop owner status.");
    }

    public void changeOwnerStatus(String status, Instant now) {
        require("shop".equals(role()), Kind.INVALID_INPUT, "Invalid shop owner status.");
        validateOwnerStatus(status);
        changedStatus = status;
        updatedAt = now;
    }

    public String changedStatus() {
        return changedStatus;
    }
}
