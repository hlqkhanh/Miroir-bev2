package com.miroir.domain.extended;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.shipping.*;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.notification.Notification;
import com.miroir.domain.styling.*;
import com.miroir.domain.shared.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class RemainingDomainsTest {
    private final Instant now = Instant.parse("2026-12-03T00:00:00Z");

    @Test
    void resetChallengesEnforceExpiryAttemptsAndSingleUse() {
        var state =
                new ResetChallenge.State(
                        "r", "e", "user", "hash", 4, now.plusSeconds(60), now, null);
        assertTrue(new ResetChallenge(state).accepts("hash", now));
        assertFalse(new ResetChallenge(state).accepts("wrong", now));
        assertFalse(new ResetChallenge(state).accepts("hash", now.plusSeconds(60)));
        assertFalse(
                new ResetChallenge(
                                new ResetChallenge.State(
                                        "r",
                                        "e",
                                        "user",
                                        "hash",
                                        5,
                                        now.plusSeconds(60),
                                        now,
                                        null))
                        .accepts("hash", now));
        assertFalse(
                new ResetChallenge(
                                new ResetChallenge.State(
                                        "r", "e", "user", "hash", 0, now.plusSeconds(60), now, now))
                        .accepts("hash", now));
    }

    @Test
    void resetInputAndCooldownKeepTheExistingContract() {
        assertThrows(DomainViolation.class, () -> ResetChallenge.validateCode("12345"));
        assertThrows(DomainViolation.class, () -> ResetChallenge.validatePassword("12345"));
        var root =
                new ResetChallenge(
                        new ResetChallenge.State(
                                "r", "e", "user", "hash", 0, now.plusSeconds(600), now, null));
        assertEquals(60, root.cooldown(now));
        assertEquals(1, root.cooldown(now.plusSeconds(59)));
        assertEquals(0, root.cooldown(now.plusSeconds(60)));
    }

    @Test
    void paymentConfirmationChecksDifferentProviderContracts() {
        var root =
                new PaymentCheckout(
                        new PaymentCheckout.State(
                                "p",
                                1,
                                "owner",
                                "shop_owner",
                                "STARTER_A",
                                new Money(99000),
                                "pending",
                                null,
                                null));
        assertFalse(root.paidByProvider("PAID", 98999));
        assertTrue(root.paidByProvider("PAID", 100000));
        assertFalse(root.validWebhook(true, "00", "00", 100000));
        assertTrue(root.validWebhook(true, "00", "00", 99000));
        assertFalse(root.validWebhook(false, "00", "00", 99000));
    }

    @Test
    void latePaymentErrorsCannotDowngradeAnAlreadyPaidCheckout() {
        var root =
                new PaymentCheckout(
                        new PaymentCheckout.State(
                                "p",
                                1,
                                "owner",
                                "shop_owner",
                                "STARTER_A",
                                new Money(99000),
                                "paid",
                                null,
                                null));
        root.fail(now);
        root.providerStatus("CANCELLED", now);
        assertEquals("paid", root.status());
        assertFalse(root.changed());
    }

    @Test
    void planEligibilityAndGrantDecisionsAreDomainRules() {
        assertThrows(
                DomainViolation.class,
                () -> PaymentCheckoutPolicy.accountPlan("shop_owner", "user", false, "", "GROWTH"));
        assertThrows(
                DomainViolation.class,
                () ->
                        PaymentCheckoutPolicy.accountPlan(
                                "shop_owner", "shop_owner", true, "GROWTH", "GROWTH"));
        assertThrows(DomainViolation.class, () -> PaymentCheckoutPolicy.reuse(false, "pending"));
        assertEquals(
                PaymentCheckoutPolicy.GrantDecision.DISCONTINUED,
                PaymentCheckoutPolicy.grant("trial"));
        assertEquals(
                PaymentCheckoutPolicy.GrantDecision.ALLOWED,
                PaymentCheckoutPolicy.grant("admin_grant"));
    }

    @Test
    void addressBookOwnsDefaultSelectionAndRemoval() {
        var book =
                new AddressBook(
                        "u",
                        List.of(
                                new AddressBook.Entry("new", false, now),
                                new AddressBook.Entry("old", true, now.minusSeconds(1))));
        assertEquals("new", book.removing("old", false).orElseThrow());
        assertThrows(DomainViolation.class, () -> book.removing("old", true));
        assertThrows(DomainViolation.class, () -> book.requireAddress("other"));
        assertTrue(new AddressBook("u", List.of()).saving(null, false, false, false).makeDefault());
        assertFalse(book.saving("old", false, false, false).writeDefault());
    }

    @Test
    void shippingPricePreservesTheStrictFreeShippingBoundary() {
        assertEquals(10000, ShippingPrice.shopDefault(500000).amount());
        assertEquals(0, ShippingPrice.shopDefault(500001).amount());
        assertThrows(DomainViolation.class, () -> ShippingPrice.shopDefault(-1));
    }

    @Test
    void shippingCredentialsPreserveMaskedAndAbsentValues() {
        var empty = new ShippingConfiguration.Credentials(null, null, false, false).merge(null, "");
        assertFalse(empty.clientPresent());
        assertFalse(empty.tokenPresent());
        var old =
                new ShippingConfiguration.Credentials("client", "secret", true, true)
                        .merge("new", "******cret");
        assertEquals("secret", old.apiToken());
        assertEquals("new", old.clientId());
        var root = new ShippingConfiguration("s", "GHN", false, empty);
        assertThrows(
                DomainViolation.class, () -> root.configure(true, false, false, null, null, now));
    }

    @Test
    void reviewSummaryPreservesRoundingMajorityAndRecentComments() {
        var reviews = new ArrayList<ReviewSummary.Signal>();
        for (int i = 0; i < 10; i++)
            reviews.add(
                    new ReviewSummary.Signal(
                            i % 2 == 0 ? 4 : 5,
                            "comment-" + i,
                            i < 5 ? "true_to_size" : "too_small"));
        var summary = ReviewSummary.calculate("p", reviews, now);
        assertEquals(4.5, summary.average());
        assertTrue(summary.trueToSize());
        assertEquals(8, summary.commonFeedback().size());
        assertEquals("comment-2", summary.commonFeedback().getFirst());
        assertEquals("10 user reviews, average 4.5/5.", summary.text());
        assertThrows(DomainViolation.class, () -> ProductReview.validateRating(4.5));
    }

    @Test
    void preferenceFeedbackSupportsPositiveNegativeAndCustomEvents() {
        assertTrue(
                new FashionPreferenceFeedback(
                                "u",
                                "purchased",
                                List.of("p"),
                                List.of(),
                                List.of(),
                                List.of(),
                                "",
                                now)
                        .positive());
        assertTrue(
                new FashionPreferenceFeedback(
                                "u",
                                "returned",
                                List.of("p"),
                                List.of(),
                                List.of(),
                                List.of(),
                                "",
                                now)
                        .negative());
        var custom =
                new FashionPreferenceFeedback(
                        "u", "dismissed", List.of(), List.of(), List.of(), List.of(), "", now);
        assertFalse(custom.positive());
        assertFalse(custom.negative());
        assertThrows(
                DomainViolation.class,
                () ->
                        new FashionPreferenceFeedback(
                                "u", "", List.of(), List.of(), List.of(), List.of(), "", now));
    }

    @Test
    void jobLifecycleRejectsReopeningAndInvalidCounts() {
        var root =
                new CatalogJob(
                        new CatalogJob.State(
                                "j",
                                CatalogJob.Kind.AI_UPDATE,
                                "o",
                                "s",
                                "pending",
                                2,
                                0,
                                0,
                                now,
                                now,
                                null));
        root.progress("processing", null, 1L, null, false, null, false, null, now);
        root.progress("completed", null, null, 1L, false, null, true, now, now);
        assertThrows(
                DomainViolation.class,
                () -> root.progress("processing", null, null, null, false, null, false, null, now));
        assertThrows(
                DomainViolation.class,
                () -> root.progress(null, null, -1L, null, false, null, false, null, now));
    }

    @Test
    void notificationReadRequiresTheCorrectAudienceAndMember() {
        var root =
                new Notification(
                        new Notification.State(
                                "n", "shop", "owner", "test", "title", "message", null, null, now,
                                null));
        assertThrows(DomainViolation.class, () -> root.read("user", "owner", now));
        assertThrows(DomainViolation.class, () -> root.read("shop", "other", now));
        root.read("shop", "owner", now);
        assertEquals(now, root.readAt());
    }

    @Test
    void fitConsentAndFeedbackOwnershipAreEnforcedInDomain() {
        assertThrows(
                DomainViolation.class,
                () ->
                        FitRecommendationPolicy.evaluate(
                                new com.miroir.domain.styling.FitModels.Profile(
                                        false,
                                        "",
                                        new com.miroir.domain.styling.FitModels.Measurements(
                                                0, 0, 0, 0, 0, 0)),
                                new com.miroir.domain.styling.FitModels.Product("", "", List.of()),
                                ""));
        assertThrows(DomainViolation.class, () -> FitFeedback.validateOutcome("invalid"));
        assertThrows(
                DomainViolation.class,
                () ->
                        new FitFeedback.OrderLine("u", "delivered", "s", "p", "v", true)
                                .authorize("other"));
        assertThrows(
                DomainViolation.class,
                () -> new FitObservation("id", "actor", "p", "s", "v", "invalid", "", "", now));
    }

    @Test
    void planConfigurationKeepsPriceAndTrialRestrictions() {
        assertThrows(DomainViolation.class, () -> PlanConfiguration.validate(1.5, true, false));
        assertThrows(DomainViolation.class, () -> PlanConfiguration.validate(99000, false, false));
        assertThrows(DomainViolation.class, () -> PlanConfiguration.validate(99000, true, true));
        PlanConfiguration.validate(0, true, false);
    }
}
