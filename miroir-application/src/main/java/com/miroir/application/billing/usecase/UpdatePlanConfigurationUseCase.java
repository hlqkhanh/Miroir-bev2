package com.miroir.application.billing.usecase;

import com.miroir.domain.billing.model.PlanConfiguration;
import com.miroir.domain.billing.repository.PlanConfigurationRepository;

public final class UpdatePlanConfigurationUseCase {
    private final PlanConfigurationRepository plans;

    public UpdatePlanConfigurationUseCase(PlanConfigurationRepository plans) {
        this.plans = plans;
    }

    public void execute(PlanConfiguration plan) {
        plans.save(plan);
    }
}
