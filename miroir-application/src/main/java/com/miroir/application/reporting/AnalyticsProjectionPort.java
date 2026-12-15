package com.miroir.application.reporting;

import java.util.Map;

/** Read models and immutable telemetry only; no order/account/payment business writes. */
public interface AnalyticsProjectionPort {
    void appendShopEvent(Map<String, Object> event);

    Map<String, Object> appendShopEvent(
            com.miroir.application.reporting.model.ShopEventProjection event);

    void cacheAdvice(String key, Map<String, Object> advice);

    void saveStrategyReport(String owner, String cycle, Map<String, Object> report);

    long removeSimulatedEvents();
}
