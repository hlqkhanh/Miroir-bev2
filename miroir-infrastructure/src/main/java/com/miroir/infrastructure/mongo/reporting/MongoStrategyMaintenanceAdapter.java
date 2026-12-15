package com.miroir.infrastructure.mongo.reporting;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.reporting.StrategyMaintenancePort;
import com.miroir.domain.reporting.StrategyReportSchedule;
import com.miroir.application.shared.Store;
import java.util.*;

public final class MongoStrategyMaintenanceAdapter implements StrategyMaintenancePort {
    private final Store store;

    public MongoStrategyMaintenanceAdapter(Store store) {
        this.store = store;
    }

    public List<StrategyReportSchedule> candidates() {
        return store
                .find(
                        "billing_cycles",
                        m("planCode", m("$in", List.of("GROWTH", "PRO_INSIGHT")), "status", "open"),
                        m("startsAt", 1),
                        0,
                        20)
                .stream()
                .map(
                        c ->
                                new StrategyReportSchedule(
                                        text(c, "ownerId"),
                                        text(c, "id"),
                                        text(c, "planCode"),
                                        text(c, "status"),
                                        store.one(
                                                        "shop_strategy_reports",
                                                        m(
                                                                "ownerId",
                                                                c.get("ownerId"),
                                                                "cycleId",
                                                                c.get("id")))
                                                != null))
                .toList();
    }
}
