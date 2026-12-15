package com.miroir.domain.returns.model;

import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.domain.shared.Money;
import java.time.*;
import java.util.*;

public final class ReturnRequest {
    public record State(
            String id,
            String orderId,
            String userId,
            String shopId,
            String status,
            String instructions,
            Instant createdAt,
            Instant updatedAt,
            Instant inventoryRestockedAt,
            Money refundAmount,
            List<ReturnLine> lines) {
        public State {
            lines = List.copyOf(lines);
        }
    }

    public record Event(
            String status, String actorType, String actorId, String note, Instant createdAt) {}

    private final State original;
    private String status, instructions;
    private Instant updatedAt, restockedAt;
    private boolean restock, instructionsChanged;
    private final List<Event> events = new ArrayList<>();

    public ReturnRequest(State state) {
        original = state;
        status = state.status();
        instructions = state.instructions();
        updatedAt = state.updatedAt();
        restockedAt = state.inventoryRestockedAt();
    }

    public static ReturnRequest create(ReturnDraft d) {
        validateOrder(d.orderStatus(), d.paymentStatus(), d.deliveredAt(), d.now());
        require(!d.reason().isBlank(), Kind.INVALID_INPUT, "Return reason is required.");
        require(
                d.imageCount() <= 3,
                Kind.INVALID_INPUT,
                "A maximum of three return images is allowed.");
        require(
                List.of(d.bankName(), d.accountNumber(), d.accountHolder()).stream()
                        .allMatch(v -> !v.trim().isBlank()),
                Kind.INVALID_INPUT,
                "Refund bank name, account number and account holder are required.");
        require(
                !d.selections().isEmpty(),
                Kind.INVALID_INPUT,
                "Select at least one product to return.");
        validateAllocation(d.selections());
        require(
                d.lines().size() == d.selections().size(),
                Kind.INVALID_INPUT,
                "Return items must match the selected quantities.");
        for (var line : d.lines()) {
            var selection =
                    d.selections().stream()
                            .filter(i -> i.variantId().equals(line.variantId()))
                            .findFirst()
                            .orElse(null);
            require(
                    selection != null
                            && selection.quantity() == line.quantity()
                            && line.refund().amount() >= 0,
                    Kind.INVALID_INPUT,
                    "Return items must match the selected quantities.");
        }
        var amount = d.lines().stream().map(ReturnLine::refund).reduce(Money.zero(), Money::add);
        var root =
                new ReturnRequest(
                        new State(
                                d.id(),
                                d.orderId(),
                                d.userId(),
                                d.shopId(),
                                "requested",
                                null,
                                d.now(),
                                d.now(),
                                null,
                                amount,
                                d.lines()));
        root.event("requested", "customer", d.userId(), d.reason(), d.now());
        return root;
    }

    private void event(String next, String actor, String id, String note, Instant now) {
        events.add(new Event(next, actor, id, note.trim(), now));
    }

    public void requireCustomer(String id) {
        require(
                Objects.equals(original.userId(), id),
                Kind.NOT_FOUND,
                "Return request was not found.");
    }

    public void requireShop(String shop) {
        require(
                Objects.equals(original.shopId(), shop),
                Kind.NOT_FOUND,
                "Return request was not found.");
    }

    public void decide(
            String actor, boolean approved, String reason, String instructions, Instant now) {
        require(
                "requested".equals(status),
                Kind.CONFLICT,
                "Return request cannot be decided from its current state.");
        require(!reason.isBlank(), Kind.INVALID_INPUT, "A decision reason is required.");
        require(
                !approved || !instructions.isBlank(),
                Kind.INVALID_INPUT,
                "Return instructions are required when approving.");
        status = approved ? "approved" : "rejected";
        if (approved) {
            this.instructions = instructions.trim();
            instructionsChanged = true;
        }
        updatedAt = now;
        event(status, "shop", actor, reason, now);
    }

    public void ship(String user, String tracking, int images, Instant now) {
        require("approved".equals(status), Kind.CONFLICT, "Return shipment is not expected yet.");
        require(
                !tracking.isBlank() && images > 0,
                Kind.INVALID_INPUT,
                "Tracking code and at least one shipping receipt image are required.");
        status = "return_shipped";
        updatedAt = now;
        event(status, "customer", user, tracking, now);
    }

    public void receive(String owner, Instant now) {
        require(
                "return_shipped".equals(status),
                Kind.CONFLICT,
                "Return shipment has not been submitted.");
        require(restockedAt == null, Kind.CONFLICT, "Return state changed; reload and try again.");
        restockedAt = now;
        restock = true;
        updatedAt = now;
        event("received", "shop", owner, "Return received", now);
        status = "refund_pending";
        event(status, "system", null, "Awaiting refund", now);
    }

    public void refund(String owner, String note, boolean proof, Instant now) {
        require("refund_pending".equals(status), Kind.CONFLICT, "Return refund is not pending.");
        require(proof, Kind.INVALID_INPUT, "Refund proof is required.");
        status = "refunded";
        updatedAt = now;
        event(status, "shop", owner, note, now);
    }

    public void escalate(String user, String message, Instant now) {
        boolean overdue =
                "requested".equals(status)
                        && original.createdAt() != null
                        && Duration.between(original.createdAt(), now).toMillis() >= 72 * 3600000L;
        require(
                "rejected".equals(status) || overdue,
                Kind.CONFLICT,
                "This return can only be escalated after rejection or 72 hours without a shop decision.");
        status = "disputed";
        updatedAt = now;
        event(status, "customer", user, message, now);
    }

    public void adminDecide(
            String admin, boolean approved, String reason, String instructions, Instant now) {
        require("disputed".equals(status), Kind.CONFLICT, "Return is not under dispute.");
        require(
                !reason.isBlank() && (!approved || !instructions.isBlank()),
                Kind.INVALID_INPUT,
                "Decision reason and return instructions are required when approving.");
        status = approved ? "approved" : "rejected";
        if (approved) this.instructions = instructions.trim();
        instructionsChanged = true;
        updatedAt = now;
        event(status, "admin", admin, reason, now);
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public String status() {
        return status;
    }

    public String instructions() {
        return instructions;
    }

    public boolean instructionsChanged() {
        return instructionsChanged;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant restockedAt() {
        return restockedAt;
    }

    public boolean needsRestock() {
        return restock;
    }

    public List<Event> events() {
        return List.copyOf(events);
    }

    public static final java.util.List<String> RESERVING_STATUSES =
            java.util.List.of(
                    "requested",
                    "approved",
                    "return_shipped",
                    "received",
                    "refund_pending",
                    "refunded",
                    "disputed");

    public static void validateOrder(
            String orderStatus, String paymentStatus, Instant delivered, Instant now) {
        require(
                "delivered".equals(orderStatus)
                        && "paid".equals(paymentStatus)
                        && delivered != null,
                Kind.CONFLICT,
                "Only delivered and paid orders can be returned.");
        require(
                Duration.between(delivered, now).toMillis() <= 7 * 86400000L,
                Kind.CONFLICT,
                "The 7-day return window has expired.");
    }

    public static void validateAllocation(java.util.List<ReturnDraft.Selection> lines) {
        require(!lines.isEmpty(), Kind.INVALID_INPUT, "Select at least one product to return.");
        var seen = new HashSet<String>();
        for (var line : lines) {
            require(
                    !line.variantId().isBlank() && line.quantity() > 0,
                    Kind.INVALID_INPUT,
                    "Each return item needs a product variant and positive quantity.");
            require(
                    seen.add(line.variantId()),
                    Kind.INVALID_INPUT,
                    "Duplicate return product variant.");
            require(
                    line.exists()
                            && Math.addExact(line.quantity(), line.reserved()) <= line.ordered(),
                    Kind.CONFLICT,
                    "Return quantity exceeds the remaining quantity of an order item.");
        }
    }
}
