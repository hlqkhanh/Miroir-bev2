package com.miroir.domain.returns;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.returns.model.Dispute;
import com.miroir.domain.shared.DomainViolation;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class DisputeTest {
    @Test
    void refundDisputeWaitsSeventyTwoHoursOrAnAlreadyRefundedPayment() {
        var now = Instant.now();
        assertThrows(
                DomainViolation.class,
                () ->
                        Dispute.requireRefundEligible(
                                "refund_pending", now.minus(Duration.ofHours(71)), now));
        Dispute.requireRefundEligible("refund_pending", now.minus(Duration.ofHours(72)), now);
        Dispute.requireRefundEligible("refunded", null, now);
    }

    @Test
    void closedDisputeRejectsRepliesAndAdminResolutionPreservesTheContract() {
        var now = Instant.now();
        var root =
                new Dispute(
                        new Dispute.State(
                                "d", "o", "u", "s", "refund_not_received", "open", now, now));
        root.update("resolved", "admin", "Paid back", null, now);
        assertThrows(
                DomainViolation.class,
                () ->
                        root.reply(
                                new Dispute.Message(
                                        "m", "customer", "u", "Hello", List.of(), now)));
        assertEquals("Paid back", root.resolution().text());
        root.update("under_review", "admin", null, null, now);
        assertEquals("under_review", root.status());
    }

    @Test
    void memberScopeAndAttachmentLimitsAreChecked() {
        var now = Instant.now();
        var root =
                new Dispute(
                        new Dispute.State(
                                "d", "o", "u", "s", "refund_not_received", "open", now, now));
        assertThrows(
                DomainViolation.class, () -> root.requireParticipant("customer", "other", null));
        assertThrows(
                DomainViolation.class, () -> root.requireParticipant("shop", "owner", "other"));
        assertThrows(DomainViolation.class, () -> Dispute.validateReply("", 0));
        assertThrows(DomainViolation.class, () -> Dispute.validateReply("Hello", 4));
        root.reply(new Dispute.Message("m", "shop", "owner", "Checking", List.of(), now));
        assertEquals("shop_responded", root.status());
    }
}
