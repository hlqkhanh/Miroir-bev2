package com.miroir.domain.shipping;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public final class AddressBook {
    public record Entry(String id, boolean isDefault, Instant createdAt) {}

    public record SaveDecision(boolean makeDefault, boolean writeDefault) {}

    private final String userId;
    private final List<Entry> entries;

    public AddressBook(String userId, List<Entry> entries) {
        this.userId = userId;
        this.entries = List.copyOf(entries);
    }

    public Entry requireAddress(String id) {
        return entries.stream()
                .filter(e -> e.id().equals(id))
                .findFirst()
                .orElseThrow(
                        () ->
                                new com.miroir.domain.shared.DomainViolation(
                                        Kind.NOT_FOUND, "Address was not found."));
    }

    public SaveDecision saving(
            String id, boolean isDefault, boolean setAsDefault, boolean defaultProvided) {
        if (id != null) requireAddress(id);
        boolean make = entries.isEmpty() || isDefault || setAsDefault;
        return new SaveDecision(make, id == null || defaultProvided || make);
    }

    public Optional<String> removing(String id, boolean selectedInCart) {
        var current = requireAddress(id);
        require(!selectedInCart, Kind.CONFLICT, "This address is currently selected in your cart.");
        return current.isDefault()
                ? entries.stream().filter(e -> !e.id().equals(id)).findFirst().map(Entry::id)
                : Optional.empty();
    }

    public String userId() {
        return userId;
    }

    public List<Entry> entries() {
        return entries;
    }
}
