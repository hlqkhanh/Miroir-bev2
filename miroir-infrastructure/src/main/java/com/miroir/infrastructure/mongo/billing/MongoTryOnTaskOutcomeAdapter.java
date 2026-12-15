package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.application.styling.TryOnTaskOutcomePort;
import com.miroir.domain.billing.model.TryOnTaskOutcome;
import java.util.Date;

public final class MongoTryOnTaskOutcomeAdapter implements TryOnTaskOutcomePort {
    private final Store store;

    public MongoTryOnTaskOutcomeAdapter(Store store) {
        this.store = store;
    }

    public void record(TryOnTaskOutcome outcome, Object error) {
        var patch = m("completedAt", Date.from(outcome.completedAt()));
        if (outcome.reason() == TryOnTaskOutcome.Reason.COMPLETED_WITHOUT_IMAGES)
            patch.put("settlementNote", "completed_without_images");
        else patch.put("failure", error);
        store.update(
                "billing_tryon_tasks",
                m("taskId", outcome.taskId(), "completedAt", m("$exists", false)),
                m("$set", patch),
                false,
                false);
    }
}
