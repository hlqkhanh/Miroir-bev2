package com.miroir.application.reporting.usecase;

import com.miroir.application.reporting.StrategyMaintenancePort;
import com.miroir.application.shared.ApiFailure;
import java.util.function.BiConsumer;

public final class RunStrategyReportsUseCase {
    private final StrategyMaintenancePort schedules;
    private final BiConsumer<String, String> generate;

    public RunStrategyReportsUseCase(
            StrategyMaintenancePort schedules, BiConsumer<String, String> generate) {
        this.schedules = schedules;
        this.generate = generate;
    }

    public void execute() {
        for (var cycle : schedules.candidates()) {
            if (!cycle.due()) continue;
            try {
                generate.accept(cycle.ownerId(), cycle.cycleId());
            } catch (RuntimeException e) {
                if (!(e instanceof ApiFailure a && a.status() == 404))
                    System.getLogger(getClass().getName())
                            .log(
                                    System.Logger.Level.ERROR,
                                    "Strategy report generation failed: "
                                            + e.getClass().getSimpleName());
            }
        }
    }
}
