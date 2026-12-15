package com.miroir.application.reporting;

import java.util.Map;

public interface ReportAssetsPort {
    String strategyInstruction();

    Map<String, Object> strategyDemo();
}
