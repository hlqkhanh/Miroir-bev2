package com.miroir.domain.billing.repository;

import com.miroir.domain.billing.model.PlanConfiguration;

public interface PlanConfigurationRepository {
    void save(PlanConfiguration plan);
}
