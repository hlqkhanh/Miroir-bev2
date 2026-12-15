package com.miroir.domain.identity;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.identity.model.Account;
import com.miroir.domain.conversation.model.*;
import com.miroir.domain.shared.DomainViolation;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AccountAndConversationTest {
    @Test
    void ownerRegistrationWaitsForApprovalAndRequiresStrongerPassword() {
        assertThrows(
                DomainViolation.class,
                () ->
                        Account.validateRegistration(
                                "shop", "owner@example.test", "Owner", "1234567"));
        var root =
                Account.register("o", "shop", "owner@example.test", "Owner", "hash", Instant.now());
        assertEquals("pending", root.original().status());
        assertEquals(
                "This shop owner account is pending admin approval.",
                assertThrows(DomainViolation.class, root::requireLoginActive).getMessage());
    }

    @Test
    void skippingDoesNotEraseACompletedProfile() {
        var now = Instant.now();
        var root =
                new Account(
                        new Account.State(
                                "u",
                                "user",
                                "u@example.test",
                                "User",
                                "hash",
                                "active",
                                true,
                                false,
                                now,
                                now),
                        false);
        root.completeProfile(true, now);
        assertTrue(root.completed());
        assertTrue(root.skipped());
        assertFalse(root.completedChanged());
    }

    @Test
    void messageContentIsValidatedAndPreviewIsBounded() {
        var now = Instant.now();
        var user = new ChatParticipant("user", "u", null);
        assertThrows(
                DomainViolation.class,
                () -> new ChatMessage("m", "c", user, "", "client", 0, null, null, now));
        assertThrows(
                DomainViolation.class,
                () -> new ChatMessage("m", "c", user, "Hi", "client", 4, null, null, now));
        assertEquals(
                160,
                new ChatMessage("m", "c", user, "a".repeat(200), "client", 0, null, null, now)
                        .preview()
                        .length());
        assertEquals(
                "Product: Shirt",
                new ChatMessage("m", "c", user, "", "client", 0, "product", "Shirt", now)
                        .preview());
    }

    @Test
    void conversationRejectsAnUnrelatedUserOrShop() {
        var root = new Conversation(new Conversation.State("c", "u", "s", 0, 0));
        assertThrows(
                DomainViolation.class,
                () -> root.markRead(new ChatParticipant("user", "other", null), Instant.now()));
        assertThrows(
                DomainViolation.class,
                () -> root.markRead(new ChatParticipant("shop", "owner", "other"), Instant.now()));
        root.markRead(new ChatParticipant("shop", "owner", "s"), Instant.now());
        assertEquals("shop", root.reader().type());
    }
}
