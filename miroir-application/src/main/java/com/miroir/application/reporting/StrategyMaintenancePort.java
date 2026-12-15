package com.miroir.application.reporting;

import com.miroir.domain.reporting.StrategyReportSchedule;
import java.util.List;

public interface StrategyMaintenancePort {
    List<StrategyReportSchedule> candidates();
}
