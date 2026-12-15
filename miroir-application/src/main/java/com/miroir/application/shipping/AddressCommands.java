package com.miroir.application.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.shipping.*;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;

public class AddressCommands {
    public Optional<com.miroir.application.shipping.model.RecipientSnapshot> recipient(
            String userId, String addressId) {
        return details.recipient(userId, addressId);
    }

    private final AddressBookRepository books;

    private final AddressDetailsPort details;

    public AddressCommands(AddressBookRepository books, AddressDetailsPort details) {
        this.books = books;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> save(
            String user,
            String id,
            com.miroir.application.shipping.command.AddressEditCommand inputCommand,
            Function<
                            com.miroir.application.shipping.command.AddressEditCommand,
                            com.miroir.application.shipping.model.NormalizedAddress>
                    normalize) {
        return DomainFailures.translate(
                () -> {
                    books.serialize(user, Instant.now());
                    var book = books.find(user);
                    if (id != null) book.requireAddress(id);
                    var before = id == null ? null : details.stored(user, id);
                    var combined =
                            before == null ? inputCommand : before.input().overlay(inputCommand);
                    var normalized = normalize.apply(combined);
                    boolean migration =
                            before != null
                                    && !"v2".equals(str(before.input().addressVersion()))
                                    && normalized.location() != null
                                    && normalized.location().v2();
                    if (migration)
                        normalized =
                                new com.miroir.application.shipping.model.NormalizedAddress(
                                        normalized.label(),
                                        normalized.contact(),
                                        normalized.location(),
                                        normalized.fullAddress(),
                                        true);
                    var decision =
                            book.saving(
                                    id,
                                    Boolean.TRUE.equals(inputCommand.isDefault()),
                                    Boolean.TRUE.equals(inputCommand.setAsDefault()),
                                    (inputCommand.isDefault() != null));
                    var now = Instant.now();
                    if (decision.makeDefault()) books.clearDefaults(user, now);
                    var address =
                            new CustomerAddress(
                                    id == null ? UUID.randomUUID().toString() : id,
                                    user,
                                    normalized.contact(),
                                    decision.writeDefault() ? decision.makeDefault() : null,
                                    id == null,
                                    before == null ? now : before.createdAt(),
                                    now);
                    return details.save(address, normalized);
                });
    }

    public Map<String, Object> presentation(
            com.miroir.application.shipping.model.NormalizedAddress value) {
        return details.presentation(value);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> select(String user, String id) {
        return DomainFailures.translate(
                () -> {
                    books.serialize(user, Instant.now());
                    books.find(user).requireAddress(id);
                    var row = copy(details.find(user, id));
                    var now = Instant.now();
                    books.clearDefaults(user, now);
                    books.selectDefault(user, id, now);
                    row.put("isDefault", true);
                    return row;
                });
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> remove(String user, String id) {
        return DomainFailures.translate(
                () -> {
                    books.serialize(user, Instant.now());
                    var book = books.find(user);
                    var replacement = book.removing(id, details.selectedInCart(user, id));
                    var row = details.find(user, id);
                    books.remove(user, id);
                    replacement.ifPresent(next -> select(user, next));
                    return row;
                });
    }
}
