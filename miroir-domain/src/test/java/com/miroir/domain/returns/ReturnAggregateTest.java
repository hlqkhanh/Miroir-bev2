package com.miroir.domain.returns;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.returns.model.*;
import com.miroir.domain.shared.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ReturnAggregateTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");

    private ReturnDraft draft(long quantity, long reserved, long ordered, Instant delivered) {
        return new ReturnDraft(
                "r",
                "o",
                "u",
                "s",
                "delivered",
                "paid",
                delivered,
                "Wrong size",
                0,
                "Bank",
                "123",
                "Customer",
                List.of(new ReturnLine("p", "v", quantity, new Money(100))),
                List.of(new ReturnDraft.Selection("v", quantity, reserved, ordered, true)),
                now);
    }

    private ReturnRequest request() {
        return ReturnRequest.create(draft(1, 0, 2, now.minus(Duration.ofDays(1))));
    }

    @Test
    void fullReturnLifecycleRequiresReceiptBeforeRefundAndRestocksOnce() {
        var r = request();
        assertThrows(DomainViolation.class, () -> r.refund("owner", "", true, now));
        r.decide("owner", true, "Accepted", "Send to shop", now);
        r.ship("u", "TRACK", 1, now);
        r.receive("owner", now);
        assertEquals("refund_pending", r.status());
        assertTrue(r.needsRestock());
        assertEquals(
                List.of("requested", "approved", "return_shipped", "received", "refund_pending"),
                r.events().stream().map(ReturnRequest.Event::status).toList());
        assertThrows(DomainViolation.class, () -> r.receive("owner", now));
        assertThrows(DomainViolation.class, () -> r.refund("owner", "", false, now));
        r.refund("owner", "Done", true, now);
        assertEquals("refunded", r.status());
        assertThrows(DomainViolation.class, () -> r.refund("owner", "", true, now));
    }

    @Test
    void reservedQuantitiesAndSevenDayWindowAreEnforced() {
        assertThrows(DomainViolation.class, () -> ReturnRequest.create(draft(1, 1, 1, now)));
        assertThrows(
                DomainViolation.class,
                () -> ReturnRequest.create(draft(1, 0, 1, now.minus(Duration.ofDays(8)))));
    }

    @Test
    void rejectionCanBeEscalatedAndOnlyAdminDecisionRestartsTheReturn() {
        var r = request();
        r.decide("owner", false, "Rejected", "", now);
        r.escalate("u", "Please review", now);
        assertEquals("disputed", r.status());
        assertThrows(DomainViolation.class, () -> r.decide("owner", true, "Approved", "Send", now));
        r.adminDecide("admin", true, "Approved by admin", "Admin address", now);
        assertEquals("approved", r.status());
        assertEquals("Admin address", r.instructions());
    }

    @Test
    void escalationWaitsForSeventyTwoHoursWithoutAShopDecision() {
        var r = request();
        assertThrows(
                DomainViolation.class, () -> r.escalate("u", "", now.plus(Duration.ofHours(71))));
        r.escalate("u", "", now.plus(Duration.ofHours(72)));
        assertEquals("disputed", r.status());
    }

    @Test
    void ownershipChecksDoNotExposeAnotherCustomersReturn() {
        var r = request();
        assertThrows(DomainViolation.class, () -> r.requireCustomer("other"));
        assertThrows(DomainViolation.class, () -> r.requireShop("other-shop"));
        assertEquals("requested", r.status());
    }
}
