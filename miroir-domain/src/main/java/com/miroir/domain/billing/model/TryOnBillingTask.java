package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;

public final class TryOnBillingTask {
    private final String taskId, ownerId, cycleId;
    private final Money overagePrice;
    private final long originalSettled;
    private long settled;

    public TryOnBillingTask(
            String taskId, String ownerId, String cycleId, Money overagePrice, long settled) {
        this.taskId = taskId;
        this.ownerId = ownerId;
        this.cycleId = cycleId;
        this.overagePrice = overagePrice;
        this.originalSettled = settled;
        this.settled = settled;
    }

    public long settleTo(long images) {
        if (images <= settled) return 0;
        long delta = Math.subtractExact(images, settled);
        settled = images;
        return delta;
    }

    public String taskId() {
        return taskId;
    }

    public String ownerId() {
        return ownerId;
    }

    public String cycleId() {
        return cycleId;
    }

    public Money overagePrice() {
        return overagePrice;
    }

    public long settled() {
        return settled;
    }

    public long originalSettled() {
        return originalSettled;
    }
}
