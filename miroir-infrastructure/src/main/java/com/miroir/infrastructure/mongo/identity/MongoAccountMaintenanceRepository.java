package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;
import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.shared.Store;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.identity.repository.AccountMaintenanceRepository;
import java.time.Instant;
import java.util.*;

public final class MongoAccountMaintenanceRepository implements AccountMaintenanceRepository {
    private final Store store;
    private final CatalogCacheOutboxPort outbox;

    public MongoAccountMaintenanceRepository(Store store) {
        this(store, CatalogCacheOutboxPort.disabled());
    }

    public MongoAccountMaintenanceRepository(Store store, CatalogCacheOutboxPort outbox) {
        this.store = store;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    public List<String> shopsForOwner(String owner) {
        return store.find("shops", m("ownerId", owner), m(), 0, 0).stream()
                .map(s -> text(s, "id"))
                .toList();
    }

    public List<MediaAsset> catalogMedia(List<String> shops) {
        var assets = new LinkedHashMap<String, MediaAsset>();
        for (var p : store.find("products", m("shopId", m("$in", shops)), m(), 0, 0))
            if (!text(p, "imagePublicId").isBlank())
                assets.put(
                        text(p, "imagePublicId"),
                        new MediaAsset(text(p, "imagePublicId"), text(p, "imageUrl")));
        return List.copyOf(assets.values());
    }

    public void removeCatalog(List<String> shops) {
        if (!shops.isEmpty()) {
            store.delete("products", m("shopId", m("$in", shops)), true);
            outbox.recordInvalidation("products", String.join(",", shops), Instant.now());
        }
    }

    public void closeShop(AccountClosure.ClosedShop closed) {
        var shop = store.one("shops", m("id", closed.id(), "ownerId", closed.ownerId()));
        require(
                shop != null,
                Kind.CONFLICT,
                "Shop changed while its owner account was being deleted.");
        var unset = m();
        for (String key : shop.keySet())
            if (!List.of("_id", "id", "slug", "name", "status", "closedAt").contains(key))
                unset.put(key, "");
        var update =
                m(
                        "$set",
                        m(
                                "id",
                                closed.id(),
                                "slug",
                                closed.slug(),
                                "name",
                                closed.name(),
                                "status",
                                closed.status(),
                                "closedAt",
                                Date.from(closed.closedAt())));
        if (!unset.isEmpty()) update.put("$unset", unset);
        require(
                store.update(
                                "shops",
                                m("id", closed.id(), "ownerId", closed.ownerId()),
                                update,
                                false,
                                false)
                        > 0,
                Kind.CONFLICT,
                "Shop changed while its owner account was being deleted.");
        outbox.recordInvalidation("shops", closed.id(), closed.closedAt());
    }

    public void removeAccount(AccountClosure closure) {
        if ("user".equals(closure.role())) {
            store.delete("users", m("id", closure.accountId()), false);
            for (String collection : List.of("addresses", "carts", "tryon_tasks"))
                store.delete(collection, m("userId", closure.accountId()), true);
        } else {
            store.delete(
                    "password_reset_otps",
                    m("email", closure.email(), "accountType", "shop_owner"),
                    true);
            store.delete(
                    "notifications",
                    m("audienceType", "shop", "audienceId", closure.accountId()),
                    true);
            store.delete("shop_owners", m("id", closure.accountId()), false);
            outbox.recordInvalidation("shop_owners", closure.accountId(), Instant.now());
        }
    }
}
