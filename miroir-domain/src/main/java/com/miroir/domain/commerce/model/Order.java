package com.miroir.domain.commerce.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.*;
import java.util.*;

/** Aggregate root guarding the order lifecycle and payment lifecycle. */
public final class Order {
    public record State(
            String id,
            String userId,
            String shopId,
            String code,
            OrderStatus status,
            PaymentStatus payment,
            String paymentMethod,
            OrderStatus previousStatus,
            Instant expiresAt,
            Instant paymentDueAt,
            Instant transferReportedAt,
            Instant inventoryRestockedAt,
            List<OrderLine> lines,
            boolean welcomeDiscount) {
        public State {
            lines = List.copyOf(lines);
        }
    }

    public enum Field {
        STATUS("orderStatus"),
        PAYMENT("paymentStatus"),
        PREVIOUS("previousStatusBeforeCancelRequest"),
        UPDATED("updatedAt"),
        CONFIRMED("confirmedAt"),
        DUE("paymentDueAt"),
        DELIVERED("deliveredAt"),
        BILLING_SYNC("billingSyncNeededAt"),
        REFUND_PENDING("refundPendingAt"),
        EXPIRES("expiresAt"),
        TRANSFER_REPORTED("transferReportedAt"),
        REJECTION("paymentRejectionReason"),
        PAID("paidAt"),
        RESTOCKED("inventoryRestockedAt");
        private final String wire;

        Field(String wire) {
            this.wire = wire;
        }

        public String wire() {
            return wire;
        }
    }

    private OrderDraft placement;

    public static Order place(OrderDraft draft, Instant now) {
        var root =
                new Order(
                        new State(
                                draft.id(),
                                draft.userId(),
                                draft.shopId(),
                                draft.code(),
                                OrderStatus.PENDING_CONFIRMATION,
                                "cash".equals(draft.paymentMethod())
                                        ? PaymentStatus.COD_PENDING
                                        : PaymentStatus.AWAITING_TRANSFER,
                                draft.paymentMethod(),
                                null,
                                now.plus(Duration.ofDays(1)),
                                null,
                                null,
                                null,
                                draft.lines().stream()
                                        .map(
                                                l ->
                                                        new OrderLine(
                                                                l.productId(),
                                                                l.variantId(),
                                                                l.quantity()))
                                        .toList(),
                                draft.discount().amount() > 0));
        root.placement = draft;
        root.updatedAt = now;
        return root;
    }

    public OrderDraft placement() {
        if (placement == null)
            throw new IllegalStateException("Existing order has no creation draft");
        return placement;
    }

    private final State original;
    private OrderStatus status, previous;
    private PaymentStatus payment;
    private Instant expiresAt,
            dueAt,
            transferAt,
            restockedAt,
            updatedAt,
            confirmedAt,
            deliveredAt,
            billingAt,
            refundAt,
            paidAt;
    private String rejectionReason;
    private boolean restoreStock;
    private final EnumSet<Field> changed = EnumSet.noneOf(Field.class);
    private final List<OrderHistoryEntry> events = new ArrayList<>();

    public Order(State state) {
        original = state;
        status = state.status();
        previous = state.previousStatus();
        payment = state.payment();
        expiresAt = state.expiresAt();
        dueAt = state.paymentDueAt();
        transferAt = state.transferReportedAt();
        restockedAt = state.inventoryRestockedAt();
    }

    private void changed(Instant now, Field... fields) {
        updatedAt = now;
        changed.add(Field.UPDATED);
        changed.addAll(Arrays.asList(fields));
    }

    private void history(String actor, String id, String note, Instant now) {
        events.add(new OrderHistoryEntry(status, actor, id, note.trim(), now));
    }

    private void cancelPayment(Instant now) {
        if (payment == PaymentStatus.PAID) payment = PaymentStatus.REFUND_PENDING;
        changed.add(Field.PAYMENT);
        if (payment == PaymentStatus.REFUND_PENDING) {
            refundAt = now;
            changed.add(Field.REFUND_PENDING);
        }
    }

    public void requireCustomer(String user) {
        require(
                java.util.Objects.equals(original.userId(), user),
                Kind.NOT_FOUND,
                "Order was not found.");
    }

    public void requireShop(String shop) {
        require(
                java.util.Objects.equals(original.shopId(), shop),
                Kind.NOT_FOUND,
                "Order was not found.");
    }

    public void requestCancellation(String user, String reason, Instant now) {
        requireCustomer(user);
        require(!status.terminal(), Kind.CONFLICT, "Order can no longer be cancelled.");
        if (status == OrderStatus.CANCEL_REQUESTED) return;
        boolean immediate = status == OrderStatus.PENDING_CONFIRMATION;
        previous = immediate ? previous : status;
        status = immediate ? OrderStatus.CANCELLED : OrderStatus.CANCEL_REQUESTED;
        changed(now, Field.STATUS);
        if (immediate) {
            restock(now);
            cancelPayment(now);
        } else changed.add(Field.PREVIOUS);
        history(
                "customer",
                user,
                reason.isBlank() && immediate ? "Customer cancelled" : reason,
                now);
    }

    public void transition(OrderStatus next, String owner, String reason, Instant now) {
        boolean allowed =
                switch (status) {
                    case PENDING_CONFIRMATION ->
                            next == OrderStatus.CONFIRMED || next == OrderStatus.CANCELLED;
                    case CONFIRMED ->
                            next == OrderStatus.PREPARING || next == OrderStatus.CANCELLED;
                    case PREPARING -> next == OrderStatus.SHIPPING || next == OrderStatus.CANCELLED;
                    case SHIPPING -> next == OrderStatus.DELIVERED || next == OrderStatus.CANCELLED;
                    default -> false;
                };
        require(allowed, Kind.CONFLICT, "Invalid order status transition.");
        require(
                next != OrderStatus.CANCELLED || !reason.isBlank(),
                Kind.INVALID_INPUT,
                "Cancellation reason is required.");
        status = next;
        changed(now, Field.STATUS);
        if (next == OrderStatus.CONFIRMED) {
            confirmedAt = now;
            changed.add(Field.CONFIRMED);
            if ("bank_transfer".equals(original.paymentMethod())
                    && payment == PaymentStatus.AWAITING_TRANSFER) {
                dueAt = now.plus(Duration.ofDays(1));
                changed.add(Field.DUE);
            }
        }
        if (next == OrderStatus.DELIVERED) {
            deliveredAt = now;
            billingAt = now;
            changed.addAll(EnumSet.of(Field.DELIVERED, Field.BILLING_SYNC));
        }
        if (next == OrderStatus.CANCELLED) {
            restock(now);
            cancelPayment(now);
        }
        history("shop", owner, reason, now);
    }

    public void decideCancellation(boolean approved, String owner, String reason, Instant now) {
        require(
                status == OrderStatus.CANCEL_REQUESTED,
                Kind.CONFLICT,
                "Order has no pending cancellation request.");
        status =
                approved
                        ? OrderStatus.CANCELLED
                        : (previous == null ? OrderStatus.CONFIRMED : previous);
        previous = null;
        changed(now, Field.STATUS, Field.PREVIOUS);
        if (approved) {
            restock(now);
            cancelPayment(now);
        }
        history(
                "shop",
                owner,
                reason.isBlank()
                        ? (approved ? "Cancellation approved" : "Cancellation rejected")
                        : reason,
                now);
    }

    public void reportTransfer(Instant now) {
        require(
                "bank_transfer".equals(original.paymentMethod())
                        && (payment == PaymentStatus.AWAITING_TRANSFER
                                || payment == PaymentStatus.PENDING_VERIFICATION),
                Kind.CONFLICT,
                "This order is not awaiting a bank transfer.");
        payment = PaymentStatus.PENDING_VERIFICATION;
        transferAt = now;
        dueAt = null;
        changed(now, Field.PAYMENT, Field.TRANSFER_REPORTED, Field.DUE);
    }

    public void confirmPayment(Instant now) {
        require(
                payment == PaymentStatus.COD_PENDING
                        || payment == PaymentStatus.AWAITING_TRANSFER
                        || payment == PaymentStatus.PENDING_VERIFICATION,
                Kind.CONFLICT,
                "Payment cannot be confirmed from its current state.");
        payment = PaymentStatus.PAID;
        paidAt = now;
        dueAt = null;
        billingAt = now;
        changed(now, Field.PAYMENT, Field.PAID, Field.DUE, Field.BILLING_SYNC);
    }

    public void rejectTransfer(String reason, Instant now) {
        require(
                payment == PaymentStatus.PENDING_VERIFICATION,
                Kind.CONFLICT,
                "Transfer is not pending verification.");
        require(!reason.isBlank(), Kind.INVALID_INPUT, "Rejection reason is required.");
        payment = PaymentStatus.AWAITING_TRANSFER;
        rejectionReason = reason.trim();
        dueAt = now.plus(Duration.ofDays(1));
        changed(now, Field.PAYMENT, Field.REJECTION, Field.DUE);
        if (status == OrderStatus.PENDING_CONFIRMATION) {
            expiresAt = dueAt;
            changed.add(Field.EXPIRES);
        }
    }

    public void refund(Instant now) {
        require(payment == PaymentStatus.REFUND_PENDING, Kind.CONFLICT, "Refund is not pending.");
        payment = PaymentStatus.REFUNDED;
        billingAt = now;
        changed(now, Field.PAYMENT, Field.BILLING_SYNC);
    }

    public boolean expire(Instant now) {
        boolean overdue =
                payment != PaymentStatus.PENDING_VERIFICATION
                        && ((status == OrderStatus.PENDING_CONFIRMATION
                                        && expiresAt != null
                                        && !expiresAt.isAfter(now)
                                        && transferAt == null)
                                || (status == OrderStatus.CONFIRMED
                                        && dueAt != null
                                        && !dueAt.isAfter(now)));
        if (!overdue) return false;
        restock(now);
        status = OrderStatus.EXPIRED;
        changed(now, Field.STATUS);
        history("system", null, "24-hour deadline elapsed", now);
        return true;
    }

    public void restock(Instant now) {
        if (restockedAt != null) return;
        restockedAt = now;
        restoreStock = true;
        changed.add(Field.RESTOCKED);
    }

    public State original() {
        return original;
    }

    public String id() {
        return original.id();
    }

    public OrderStatus status() {
        return status;
    }

    public PaymentStatus payment() {
        return payment;
    }

    public OrderStatus previous() {
        return previous;
    }

    public Set<Field> changes() {
        return Set.copyOf(changed);
    }

    public List<OrderHistoryEntry> events() {
        return List.copyOf(events);
    }

    public boolean needsStockRestoration() {
        return restoreStock;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public Instant dueAt() {
        return dueAt;
    }

    public Instant transferAt() {
        return transferAt;
    }

    public Instant restockedAt() {
        return restockedAt;
    }

    public Instant confirmedAt() {
        return confirmedAt;
    }

    public Instant deliveredAt() {
        return deliveredAt;
    }

    public Instant billingAt() {
        return billingAt;
    }

    public Instant refundAt() {
        return refundAt;
    }

    public Instant paidAt() {
        return paidAt;
    }

    public String rejectionReason() {
        return rejectionReason;
    }
}
