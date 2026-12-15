package com.miroir.domain.reporting;

public record StrategyReportSchedule(
        String ownerId, String cycleId, String planCode, String cycleStatus, boolean reportExists) {
    public boolean due() {
        return !reportExists
                && "open".equals(cycleStatus)
                && ("GROWTH".equals(planCode) || "PRO_INSIGHT".equals(planCode));
    }
}
