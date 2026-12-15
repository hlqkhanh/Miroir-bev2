package com.miroir.infrastructure.mongo.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.Store;
import com.miroir.application.shared.input.SnapshotInputReaders;
import com.miroir.application.shipping.AddressDetailsPort;
import com.miroir.domain.shipping.*;

import java.time.Instant;
import java.util.*;

public final class MongoAddressBookRepository implements AddressBookRepository, AddressDetailsPort {
    public Optional<com.miroir.application.shipping.model.RecipientSnapshot> recipient(
            String userId, String addressId) {
        return Optional.ofNullable(find(userId, addressId))
                .map(com.miroir.infrastructure.shipping.RecipientDocuments::read);
    }

    private final Store store;

    public MongoAddressBookRepository(Store store) {
        this.store = store;
    }

    public void serialize(String user, Instant now) {
        var row = store.one("users", m("id", user));
        if (row == null) return;
        long previous = row.get("updatedAt") instanceof Date d ? d.getTime() : Long.MIN_VALUE;
        var at =
                new Date(
                        Math.max(
                                now.toEpochMilli(),
                                previous == Long.MIN_VALUE ? now.toEpochMilli() : previous + 1));
        store.update("users", m("id", user), m("$set", m("updatedAt", at)), false, false);
    }

    public AddressBook find(String user) {
        return new AddressBook(
                user,
                store.find("user_addresses", m("userId", user), m("createdAt", -1), 0, 0).stream()
                        .map(
                                r ->
                                        new AddressBook.Entry(
                                                text(r, "id"),
                                                yes(r.get("isDefault")),
                                                r.get("createdAt") instanceof Date d
                                                        ? d.toInstant()
                                                        : null))
                        .toList());
    }

    public Map<String, Object> find(String user, String id) {
        return store.one("user_addresses", m("id", id, "userId", user));
    }

    public boolean selectedInCart(String user, String id) {
        return store.one("carts", m("userId", user, "addressId", id)) != null;
    }

    public void clearDefaults(String user, Instant now) {
        store.update(
                "user_addresses",
                m("userId", user),
                m("$set", m("isDefault", false, "updatedAt", Date.from(now))),
                true,
                false);
    }

    public void selectDefault(String user, String id, Instant now) {
        store.update(
                "user_addresses",
                m("userId", user, "id", id),
                m("$set", m("isDefault", true, "updatedAt", Date.from(now))),
                false,
                false);
    }

    public void remove(String user, String id) {
        store.delete("user_addresses", m("userId", user, "id", id), false);
    }

    public Map<String, Object> save(CustomerAddress address, Map<String, Object> details) {
        var patch = copy(details);
        for (String key : List.of("_id", "id", "userId", "createdAt", "isDefault"))
            patch.remove(key);
        var c = address.contact();
        patch.putAll(
                m(
                        "recipientName",
                        c.recipientName(),
                        "phone",
                        c.phone(),
                        "addressLine",
                        c.addressLine(),
                        "updatedAt",
                        Date.from(address.updatedAt())));
        if (address.defaultPatch() != null) patch.put("isDefault", address.defaultPatch());
        var row =
                address.isNew()
                        ? m(
                                "id",
                                address.id(),
                                "userId",
                                address.userId(),
                                "createdAt",
                                Date.from(address.createdAt()))
                        : copy(find(address.userId(), address.id()));
        row.putAll(patch);
        if (address.isNew()) store.insert("user_addresses", row);
        else
            store.update(
                    "user_addresses",
                    m("id", address.id(), "userId", address.userId()),
                    m("$set", patch),
                    false,
                    false);
        return row;
    }

    public com.miroir.application.shipping.AddressDetailsPort.Stored stored(
            String user, String id) {
        var row = find(user, id);
        return new com.miroir.application.shipping.AddressDetailsPort.Stored(
                SnapshotInputReaders.readAddressEditCommand(row),
                row.get("createdAt") instanceof Date date ? date.toInstant() : null);
    }

    public Map<String, Object> presentation(
            com.miroir.application.shipping.model.NormalizedAddress value) {
        var result =
                value.location() == null
                        ? m()
                        : com.miroir.infrastructure.shipping.LocationDocuments.resolved(
                                value.location());
        result.putAll(
                m(
                        "label",
                        value.label(),
                        "recipientName",
                        value.contact().recipientName(),
                        "phone",
                        value.contact().phone(),
                        "addressLine",
                        value.contact().addressLine()));
        if (value.fullAddress() != null) result.put("fullAddress", value.fullAddress());
        return result;
    }

    public Map<String, Object> save(
            CustomerAddress address,
            com.miroir.application.shipping.model.NormalizedAddress value) {
        var metadata = presentation(value);
        if (value.migratingToV2()) {
            var before = find(address.userId(), address.id());
            metadata.put(
                    "legacyAddress",
                    before.getOrDefault(
                            "legacyAddress",
                            pick(
                                    before,
                                    "provinceCode",
                                    "provinceName",
                                    "districtCode",
                                    "districtName",
                                    "wardCode",
                                    "wardName",
                                    "datasetVersion",
                                    "fullAddress")));
        }
        return save(address, metadata);
    }
}
