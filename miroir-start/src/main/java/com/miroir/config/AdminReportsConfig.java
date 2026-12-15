package com.miroir.config;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.reporting.*;
import com.miroir.application.shared.Store;

import org.springframework.context.annotation.*;

@Configuration
public class AdminReportsConfig {

    @Bean
    public CustomerAnalyticsSupport customerAnalytics(Store s) {
        return new CustomerAnalyticsSupport(s);
    }

    @Bean
    public CustomerOperationsSupport customerOperations(
            Store s,
            com.miroir.domain.identity.repository.CustomerAdministrationRepository customers,
            AnalyticsProjectionPort projections,
            com.miroir.application.identity.usecase.DeleteCustomersUseCase
                    transactionalDeleteCustomersUseCase) {
        return new CustomerOperationsSupport(s, projections, transactionalDeleteCustomersUseCase);
    }

    @Bean
    public RevenueReportSupport revenue(Store s, BillingSupport b) {
        return new RevenueReportSupport(s, b);
    }
}
