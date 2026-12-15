package com.miroir.config;

import com.miroir.application.reporting.*;
import com.miroir.application.shared.*;
import com.miroir.application.styling.AiGateway;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration
public class AdviceConfig {
    @Bean
    public StrategyMaintenancePort strategyMaintenance(Store store) {
        return new com.miroir.infrastructure.mongo.reporting.MongoStrategyMaintenanceAdapter(store);
    }

    @Bean
    public ReportAssetsPort reportAssets(JsonPort j) {
        return new com.miroir.infrastructure.reporting.ReportAssetsAdapter(j);
    }

    @Bean
    public ShopAdviceSupport shopAdvice(
            Store s,
            ShopAnalyticsSupport a,
            AiGateway g,
            JsonPort j,
            ReportAssetsPort p,
            Environment e,
            StrategyMaintenancePort schedules,
            AnalyticsProjectionPort projections) {
        return new ShopAdviceSupport(
                s,
                a,
                g,
                j,
                p,
                !e.getProperty("GEMINI_API_KEY", "").isBlank(),
                schedules,
                projections);
    }
}
