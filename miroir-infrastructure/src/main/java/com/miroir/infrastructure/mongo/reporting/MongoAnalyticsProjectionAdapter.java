package com.miroir.infrastructure.mongo.reporting;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.reporting.AnalyticsProjectionPort;
import com.miroir.application.shared.Store;

import java.util.*;

public final class MongoAnalyticsProjectionAdapter implements AnalyticsProjectionPort {
    private final Store store;

    public MongoAnalyticsProjectionAdapter(Store store) {
        this.store = store;
    }

    public void appendShopEvent(Map<String, Object> event) {
        store.insert("shop_events", event);
    }

    public Map<String, Object> appendShopEvent(
            com.miroir.application.reporting.model.ShopEventProjection event) {
        var row =
                m(
                        "id",
                        event.id(),
                        "eventType",
                        event.eventType(),
                        "shopId",
                        event.shopId(),
                        "productId",
                        event.productId(),
                        "userId",
                        event.userId(),
                        "metadata",
                        event.metadata(),
                        "createdAt",
                        Date.from(event.at()));
        appendShopEvent(row);
        return row;
    }

    public void cacheAdvice(String key, Map<String, Object> advice) {
        store.update("shop_advice", m("key", key), m("$setOnInsert", advice), false, true);
    }

    public void saveStrategyReport(String owner, String cycle, Map<String, Object> report) {
        store.update(
                "shop_strategy_reports",
                m("ownerId", owner, "cycleId", cycle),
                m("$set", report),
                false,
                true);
    }

    public long removeSimulatedEvents() {
        return store.delete(
                "shop_events",
                m(
                        "metadata.simulationBatch",
                        m("$in", List.of("activity-rate-88-v1", "views-boost-14x-v1"))),
                true);
    }
}
