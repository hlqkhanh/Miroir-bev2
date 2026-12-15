package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.billing.repository.*;

import java.time.Instant;
import java.util.UUID;

public class SettleTryOnTaskUseCase {

    private final BillingCycleRepository cycles;

    private final TryOnTaskRepository tasks;

    private final BillingLedgerRepository ledger;

    public SettleTryOnTaskUseCase(
            BillingCycleRepository cycles,
            TryOnTaskRepository tasks,
            BillingLedgerRepository ledger) {
        this.cycles = cycles;
        this.tasks = tasks;
        this.ledger = ledger;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, long images) {
        if (images < 1) return;
        DomainFailures.translate(
                () -> {
                    var task = tasks.findTask(id).orElse(null);
                    if (task == null) return null;
                    long delta = task.settleTo(images);
                    if (delta == 0) return null;
                    var cycle = cycles.findCycle(task.cycleId()).orElse(null);
                    if (cycle == null) return null;
                    var charge =
                            cycle.consume(
                                    delta,
                                    task.overagePrice() == null
                                            ? com.miroir.domain.shared.Money.zero()
                                            : task.overagePrice());
                    var now = Instant.now();
                    cycles.saveUsage(cycle);
                    tasks.saveSettlement(task, now);
                    if (charge.overageQuantity() > 0)
                        ledger.append(
                                new LedgerEntry(
                                        UUID.randomUUID().toString(),
                                        task.ownerId(),
                                        task.cycleId(),
                                        "tryon_overage",
                                        id,
                                        null,
                                        charge.overageQuantity(),
                                        task.overagePrice(),
                                        charge.amount(),
                                        now));
                    return null;
                });
    }
}
