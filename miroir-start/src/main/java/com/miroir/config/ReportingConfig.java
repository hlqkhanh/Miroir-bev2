package com.miroir.config;

import com.miroir.application.reporting.ShopAnalyticsSupport;
import com.miroir.application.shared.Store;

import org.springframework.context.annotation.*;

@Configuration
public class ReportingConfig {
    @Bean
    public ShopAnalyticsSupport shopAnalytics(
            Store store, com.miroir.application.reporting.AnalyticsProjectionPort projections) {
        return new ShopAnalyticsSupport(store, projections);
    }
}
