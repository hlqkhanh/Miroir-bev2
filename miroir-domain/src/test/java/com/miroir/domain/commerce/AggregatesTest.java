package com.miroir.domain.commerce;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.commerce.model.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.shared.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AggregatesTest {
    private final Instant now = Instant.parse("2026-01-31T12:00:00Z");

    private Order order(OrderStatus status, PaymentStatus payment) {
        return new Order(
                new Order.State(
                        "o",
                        "u",
                        "s",
                        "MIR1",
                        status,
                        payment,
                        "bank_transfer",
                        null,
                        now.minusSeconds(1),
                        null,
                        null,
                        null,
                        List.of(new OrderLine("p", "v", 2)),
                        true));
    }

    @Test
    void confirmedCancellationRequiresShopDecisionAndRejectedRequestResumesPreviousState() {
        var o = order(OrderStatus.CONFIRMED, PaymentStatus.PAID);
        o.requestCancellation("u", "changed mind", now);
        assertEquals(OrderStatus.CANCEL_REQUESTED, o.status());
        assertFalse(o.needsStockRestoration());
        o.decideCancellation(false, "owner", "cannot cancel", now.plusSeconds(1));
        assertEquals(OrderStatus.CONFIRMED, o.status());
        assertEquals(PaymentStatus.PAID, o.payment());
        assertNull(o.previous());
    }

    @Test
    void approvedPaidCancellationRequiresRefundAndRestoresOnlyOnce() {
        var o = order(OrderStatus.PENDING_CONFIRMATION, PaymentStatus.PAID);
        o.requestCancellation("u", "", now);
        assertEquals(OrderStatus.CANCELLED, o.status());
        assertEquals(PaymentStatus.REFUND_PENDING, o.payment());
        assertTrue(o.needsStockRestoration());
        assertEquals(now, o.restockedAt());
        assertThrows(DomainViolation.class, () -> o.requestCancellation("u", "", now));
    }

    @Test
    void cannotSkipFulfilmentStates() {
        var o = order(OrderStatus.PENDING_CONFIRMATION, PaymentStatus.COD_PENDING);
        assertThrows(
                DomainViolation.class, () -> o.transition(OrderStatus.DELIVERED, "owner", "", now));
        assertEquals(OrderStatus.PENDING_CONFIRMATION, o.status());
        assertTrue(o.changes().isEmpty());
    }

    @Test
    void paymentProofPausesExpiryAndRejectionStartsNewDeadline() {
        var o = order(OrderStatus.PENDING_CONFIRMATION, PaymentStatus.AWAITING_TRANSFER);
        o.reportTransfer(now);
        assertFalse(o.expire(now.plus(Duration.ofDays(2))));
        o.rejectTransfer("Wrong amount", now);
        assertEquals(now.plus(Duration.ofDays(1)), o.expiresAt());
        assertEquals(now.plus(Duration.ofDays(1)), o.dueAt());
    }

    @Test
    void staleExpiryCandidateDoesNotExpireAFulfilledOrder() {
        var o = order(OrderStatus.SHIPPING, PaymentStatus.PAID);
        assertFalse(o.expire(now));
        assertEquals(OrderStatus.SHIPPING, o.status());
        assertFalse(o.needsStockRestoration());
    }

    @Test
    void paidConfirmationCannotBeAppliedTwice() {
        var o = order(OrderStatus.CONFIRMED, PaymentStatus.PENDING_VERIFICATION);
        o.confirmPayment(now);
        assertThrows(DomainViolation.class, () -> o.confirmPayment(now.plusSeconds(1)));
        assertEquals(now, o.paidAt());
    }

    @Test
    void cartOwnsItsLinesAndRejectsOverstockWithoutPartialMutation() {
        var c = Cart.empty("u", now);
        c.add("p", "v", 2, 3, now);
        assertThrows(DomainViolation.class, () -> c.add("p", "v", 2, 3, now));
        assertEquals(2, c.lines().getFirst().quantity());
        assertThrows(UnsupportedOperationException.class, () -> c.lines().clear());
        c.change("p", "v", 1, 3, now);
        c.remove("p", "v", now);
        assertTrue(c.lines().isEmpty());
    }

    @Test
    void clearingCartRetainsSelectedAddress() {
        var c = Cart.empty("u", now);
        c.selectAddress("a", now);
        c.add("p", "v", 1, 2, now);
        c.clear(now);
        assertEquals("a", c.addressId());
        assertTrue(c.lines().isEmpty());
    }

    @Test
    void checkoutPricesAreComputedFromSnapshotsAndDiscountCannotExceedSubtotal() {
        var lines = List.of(new PricedOrderLine("p", "v", 2, new Money(101)));
        var draft =
                new OrderDraft(
                        "o", "u", "s", "MIR1", "cash", lines, new Money(51), new Money(30000));
        var o = Order.place(draft, now);
        assertEquals(202, draft.subtotal().amount());
        assertEquals(30151, draft.total().amount());
        assertEquals(now.plus(Duration.ofDays(1)), o.expiresAt());
        assertEquals(PaymentStatus.COD_PENDING, o.payment());
        assertThrows(
                DomainViolation.class,
                () ->
                        new OrderDraft(
                                "o",
                                "u",
                                "s",
                                "MIR1",
                                "cash",
                                lines,
                                new Money(203),
                                Money.zero()));
    }

    @Test
    void welcomeDiscountUsesOneMostExpensiveAvailableUnitAndStableTies() {
        var lines =
                List.of(
                        new CartPricing.Line(
                                "blocked", "v", "s", "blocked", new Money(1000), 2, false),
                        new CartPricing.Line("p", "v", "s", "shirt", new Money(101), 3, true),
                        new CartPricing.Line("other", "v", "s", "other", new Money(101), 1, true));
        var d = CartPricing.welcomeDiscount(lines, true).orElseThrow();
        assertEquals("p", d.productId());
        assertEquals(51, d.amount().amount());
        assertTrue(CartPricing.welcomeDiscount(lines, false).isEmpty());
    }

    @Test
    void usageChargesOnlyImagesCrossingQuotaAndTaskCountsNeverGoBackwards() {
        var c = new BillingCycle("c", 59, 60);
        var t = new TryOnBillingTask("t", "owner", "c", new Money(2500), 0);
        var charge = c.consume(t.settleTo(3), t.overagePrice());
        assertEquals(62, c.used());
        assertEquals(2, charge.overageQuantity());
        assertEquals(5000, charge.amount().amount());
        assertEquals(0, t.settleTo(3));
        assertEquals(0, t.settleTo(1));
        assertEquals(3, t.settled());
    }

    @Test
    void refundedCommissionCreatesOnlyTheRequiredLedgerAdjustment() {
        var c =
                new CommissionAccount(
                        "o",
                        "owner",
                        "cycle",
                        200000,
                        0,
                        50000,
                        0.025,
                        "delivered",
                        "paid",
                        5000,
                        1);
        assertEquals(-1250, c.reconcile().amount());
        assertEquals(3750, c.accrued());
        assertEquals(2, c.revision());
        assertEquals(0, c.reconcile().amount());
        assertEquals(2, c.revision());
    }

    @Test
    void invoiceIncludesCreditsAndHasASevenDayDeadline() {
        var entries =
                List.of(
                        new LedgerEntry(
                                "a",
                                "owner",
                                "c",
                                "commission",
                                "o",
                                1L,
                                null,
                                null,
                                new Money(5000),
                                now),
                        new LedgerEntry(
                                "b",
                                "owner",
                                "c",
                                "commission",
                                "o",
                                2L,
                                null,
                                null,
                                new Money(-1250),
                                now));
        var invoice = BillingInvoice.issue("owner", "c", entries, now).orElseThrow();
        assertEquals(3750, invoice.amount().amount());
        assertEquals(now.plus(Duration.ofDays(7)), invoice.dueAt());
        assertTrue(invoice.markPaid(123, now));
        assertFalse(invoice.markPaid(456, now.plusSeconds(1)));
        assertEquals(123, invoice.paymentOrderCode());
    }

    @Test
    void nonPositiveInvoiceBalanceIsNotCharged() {
        var entry =
                new LedgerEntry(
                        "a", "owner", "c", "commission", "o", 1L, null, null, new Money(-100), now);
        assertTrue(BillingInvoice.issue("owner", "c", List.of(entry), now).isEmpty());
    }

    @Test
    void subscriptionActivationClampsMonthEndAndRejectsStalePayment() {
        var subscription =
                new ShopSubscription(
                        new ShopSubscription.State(
                                "owner",
                                "old",
                                "STARTER_A",
                                "active",
                                now.plusSeconds(100),
                                null,
                                false,
                                false));
        var plan =
                new BillingPlan(
                        "GROWTH", "Growth", List.of(), new Money(349000), 0, 60, new Money(2500));
        var payment =
                new ActivationPayment("payment", "owner", 1, "old", plan, null, null, Money.zero());
        var activation = subscription.activate(payment, now);
        assertFalse(activation.renewal());
        assertEquals(Instant.parse("2026-02-28T12:00:00Z"), activation.expiresAt());
        assertThrows(
                DomainViolation.class,
                () ->
                        subscription.activate(
                                new ActivationPayment(
                                        "p", "owner", 2, "stale", plan, null, null, Money.zero()),
                                now));
    }

    @Test
    void scheduledRenewalKeepsTheCurrentCycleAndCannotBeScheduledTwice() {
        var plan =
                new BillingPlan(
                        "GROWTH", "Growth", List.of(), new Money(349000), 0, 60, new Money(2500));
        var expiry = now.plus(Duration.ofDays(10));
        var state =
                new ShopSubscription.State(
                        "owner", "c", "GROWTH", "active", expiry, null, false, false);
        var p = new ActivationPayment("p", "owner", 1, "c", plan, null, null, Money.zero());
        assertEquals(expiry, new ShopSubscription(state).activate(p, now).expiresAt());
        assertTrue(new ShopSubscription(state).activate(p, now).renewal());
        assertThrows(
                DomainViolation.class,
                () ->
                        new ShopSubscription(
                                        new ShopSubscription.State(
                                                "owner", "c", "GROWTH", "active", expiry, null,
                                                true, false))
                                .activate(p, now));
    }

    @Test
    void moneyOverflowIsRejectedInsteadOfWrapping() {
        assertThrows(ArithmeticException.class, () -> new Money(Long.MAX_VALUE).add(new Money(1)));
        assertThrows(ArithmeticException.class, () -> new Money(Long.MAX_VALUE).multiply(2));
    }

    @Test
    void reminderAndExpiryCommandsCheckTheCurrentCycleInsteadOfTrustingAStaleCandidate() {
        var cycle =
                new BillingCycle(
                        "c", "owner", 0, 30, now, now.plus(Duration.ofDays(2)), 31, "open", false);
        assertFalse(cycle.remind(now, true));
        assertTrue(cycle.remind(now, false));
        assertFalse(cycle.remind(now, false));
        assertFalse(cycle.closeIfExpired(now));
        assertTrue(cycle.closeIfExpired(now.plus(Duration.ofDays(3))));
        assertFalse(cycle.closeIfExpired(now.plus(Duration.ofDays(4))));
    }

    @Test
    void anInvoicePaidAfterSelectionCannotBecomeOverdue() {
        var invoice =
                new BillingInvoice(
                        "i",
                        "owner",
                        "c",
                        List.of(),
                        new Money(1000),
                        now,
                        now.plus(Duration.ofDays(7)),
                        BillingInvoice.Status.UNPAID);
        assertFalse(invoice.markOverdue(now));
        invoice.markPaid(123, now);
        assertFalse(invoice.markOverdue(now.plus(Duration.ofDays(10))));
        assertEquals(BillingInvoice.Status.PAID, invoice.status());
    }
}
