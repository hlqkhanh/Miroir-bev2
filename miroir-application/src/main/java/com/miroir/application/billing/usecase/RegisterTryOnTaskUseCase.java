package com.miroir.application.billing.usecase;

import com.miroir.domain.billing.model.TryOnRegistration;
import com.miroir.domain.billing.repository.TryOnTaskRepository;

import java.time.Instant;

public class RegisterTryOnTaskUseCase {

    private final TryOnTaskRepository tasks;

    private final CheckShopTryOnUseCase eligibility;

    public RegisterTryOnTaskUseCase(TryOnTaskRepository tasks, CheckShopTryOnUseCase eligibility) {
        this.tasks = tasks;
        this.eligibility = eligibility;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String taskId, String shop, String product, String user, String owner) {
        {
            var root = eligibility.execute(owner, "Shop subscription is inactive.");
            tasks.register(
                    new TryOnRegistration(
                            taskId,
                            shop,
                            product,
                            user,
                            owner,
                            root.state().cycleId(),
                            root.state().overagePrice(),
                            Instant.now()));
            return;
        }
    }
}
