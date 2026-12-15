package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public final class Shop {
    public enum Field {
        NAME,
        SLUG,
        STATUS,
        BANK,
        OWNER
    }

    private final String id, originalOwnerId;
    private String ownerId;
    private final Instant createdAt, originalUpdatedAt;
    private Instant updatedAt;
    private final boolean isNew;
    private String name, slug, status;
    private BankTransferSettings bank;
    private final EnumSet<Field> changed = EnumSet.noneOf(Field.class);

    public Shop(
            String id,
            String owner,
            String name,
            String slug,
            String status,
            BankTransferSettings bank,
            Instant created,
            Instant updated,
            boolean isNew) {
        this.id = id;
        this.ownerId = owner;
        this.originalOwnerId = owner;
        this.name = name;
        this.slug = slug;
        this.status = status;
        this.bank = bank;
        this.createdAt = created;
        this.updatedAt = updated;
        this.originalUpdatedAt = updated;
        this.isNew = isNew;
    }

    public static String normalizeSlug(String raw) {
        return raw.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    public static void validateNewName(String raw) {
        require(!raw.trim().isEmpty(), Kind.INVALID_INPUT, "Shop name is required.");
    }

    public static Shop create(
            String owner, String name, String requestedSlug, String status, Instant now) {
        validateNewName(name);
        String slug = normalizeSlug(requestedSlug.isBlank() ? name : requestedSlug);
        require(!slug.isEmpty(), Kind.INVALID_INPUT, "Shop slug is required.");
        var shop =
                new Shop(
                        UUID.randomUUID().toString(),
                        owner,
                        name.trim(),
                        slug,
                        Set.of("active", "inactive").contains(status) ? status : "active",
                        BankTransferSettings.empty(),
                        now,
                        now,
                        true);
        shop.changed.add(Field.BANK);
        return shop;
    }

    public void requireOwner(String owner) {
        require(Objects.equals(ownerId, owner), Kind.NOT_FOUND, "Shop was not found.");
    }

    public void rename(String name) {
        require(!name.trim().isEmpty(), Kind.INVALID_INPUT, "Shop name cannot be empty.");
        this.name = name.trim();
        changed.add(Field.NAME);
    }

    public void changeSlug(String raw) {
        String next = normalizeSlug(raw);
        require(!next.isEmpty(), Kind.INVALID_INPUT, "Shop slug cannot be empty.");
        slug = next;
        changed.add(Field.SLUG);
    }

    public void configureBank(BankTransferSettings settings) {
        bank = settings.validated();
        changed.add(Field.BANK);
    }

    public void changeStatus(String next) {
        require(
                Set.of("active", "inactive").contains(next),
                Kind.INVALID_INPUT,
                "Shop status must be active or inactive.");
        status = next;
        changed.add(Field.STATUS);
    }

    public void touched(Instant now) {
        updatedAt = now;
    }

    public String id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public String name() {
        return name;
    }

    public String slug() {
        return slug;
    }

    public String status() {
        return status;
    }

    public BankTransferSettings bank() {
        return bank;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant originalUpdatedAt() {
        return originalUpdatedAt;
    }

    public boolean isNew() {
        return isNew;
    }

    public Set<Field> changes() {
        return Set.copyOf(changed);
    }

    public static Shop administrativeCreate(
            String owner, String name, String slug, String status, Instant now) {
        validateNewName(name);
        String normalized = normalizeSlug(slug);
        require(!normalized.isBlank(), Kind.INVALID_INPUT, "Shop slug is required.");
        return new Shop(
                UUID.randomUUID().toString(),
                owner,
                name.trim(),
                normalized,
                status,
                BankTransferSettings.empty(),
                now,
                now,
                true);
    }

    public void assignOwner(String owner) {
        ownerId = owner;
        changed.add(Field.OWNER);
    }

    public String originalOwnerId() {
        return originalOwnerId;
    }
}
