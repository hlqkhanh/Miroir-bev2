package com.miroir.infrastructure.catalog.cache;

import com.mongodb.event.CommandFailedEvent;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import com.mongodb.event.CommandSucceededEvent;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Covers both MongoTemplate repositories and legacy Store writes without changing domain code. */
public final class CatalogCacheInvalidationListener implements CommandListener {
    private static final Set<String> WRITES = Set.of("insert", "update", "delete", "findAndModify");
    private static final Set<String> COLLECTIONS = Set.of(
            "products", "shops", "shop_owners", "outfits", "orders", "catalog_sales",
            "product_reviews");
    private final String database;
    private final Runnable invalidate;
    private final Set<Integer> pending = ConcurrentHashMap.newKeySet();

    public CatalogCacheInvalidationListener(String database, Runnable invalidate) {
        this.database = database;
        this.invalidate = invalidate;
    }

    @Override
    public void commandStarted(CommandStartedEvent event) {
        String name = event.getCommandName();
        // A transaction can refill a cache from pre-commit data. Invalidate again on commit,
        // including commits sent to the admin database. This intentionally over-invalidates
        // unrelated transactions rather than risking stale catalog data.
        if ("commitTransaction".equals(name)) {
            pending.add(event.getRequestId());
        } else if (database.equals(event.getDatabaseName()) && WRITES.contains(name)) {
            var collection = event.getCommand().get(name);
            if (collection != null && collection.isString()
                    && COLLECTIONS.contains(collection.asString().getValue())) {
                pending.add(event.getRequestId());
            }
        }
    }

    @Override
    public void commandSucceeded(CommandSucceededEvent event) {
        if (pending.remove(event.getRequestId())) invalidate.run();
    }

    @Override
    public void commandFailed(CommandFailedEvent event) {
        pending.remove(event.getRequestId());
    }
}
