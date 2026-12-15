package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.domain.billing.model.PlanConfiguration;
import com.miroir.domain.billing.repository.PlanConfigurationRepository;
import java.util.Date;

public final class MongoPlanConfigurationRepository implements PlanConfigurationRepository {
    private final Store store;

    public MongoPlanConfigurationRepository(Store store) {
        this.store = store;
    }

    public void save(PlanConfiguration p) {
        store.update(
                "payment_plans",
                m("code", p.code()),
                m(
                        "$set",
                        m(
                                "code",
                                p.code(),
                                "accountType",
                                p.accountType(),
                                "amount",
                                p.amount().amount(),
                                "trialEnabled",
                                false,
                                "name",
                                p.name(),
                                "description",
                                p.description(),
                                "features",
                                p.features(),
                                "updatedAt",
                                Date.from(p.updatedAt()))),
                false,
                true);
    }
}
