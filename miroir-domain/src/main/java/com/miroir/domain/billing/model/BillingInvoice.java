package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;
import java.time.*;
import java.util.*;

public final class BillingInvoice {
    public enum Status {
        UNPAID,
        OVERDUE,
        PAID
    }

    private final String id, ownerId, cycleId;
    private final List<LedgerEntry> entries;
    private final Money amount;
    private final Instant issuedAt, dueAt;
    private Status status;
    private Instant paidAt;
    private Long orderCode;

    public BillingInvoice(
            String id,
            String owner,
            String cycle,
            List<LedgerEntry> entries,
            Money amount,
            Instant issued,
            Instant due,
            Status status) {
        this.id = id;
        this.ownerId = owner;
        this.cycleId = cycle;
        this.entries = List.copyOf(entries);
        this.amount = amount;
        this.issuedAt = issued;
        this.dueAt = due;
        this.status = status;
    }

    public static Optional<BillingInvoice> issue(
            String owner, String cycle, List<LedgerEntry> entries, Instant now) {
        Money total = entries.stream().map(LedgerEntry::amount).reduce(Money.zero(), Money::add);
        if (entries.isEmpty() || total.amount() <= 0) return Optional.empty();
        return Optional.of(
                new BillingInvoice(
                        UUID.randomUUID().toString(),
                        owner,
                        cycle,
                        entries,
                        total,
                        now,
                        now.plus(Duration.ofDays(7)),
                        Status.UNPAID));
    }

    public boolean markOverdue(Instant now) {
        if (status != Status.UNPAID || dueAt == null || dueAt.isAfter(now)) return false;
        status = Status.OVERDUE;
        return true;
    }

    public boolean markPaid(long paymentOrderCode, Instant now) {
        if (status == Status.PAID) return false;
        status = Status.PAID;
        paidAt = now;
        orderCode = paymentOrderCode;
        return true;
    }

    public String id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public String cycleId() {
        return cycleId;
    }

    public List<LedgerEntry> entries() {
        return entries;
    }

    public Money amount() {
        return amount;
    }

    public Instant issuedAt() {
        return issuedAt;
    }

    public Instant dueAt() {
        return dueAt;
    }

    public Status status() {
        return status;
    }

    public Instant paidAt() {
        return paidAt;
    }

    public Long paymentOrderCode() {
        return orderCode;
    }
}
