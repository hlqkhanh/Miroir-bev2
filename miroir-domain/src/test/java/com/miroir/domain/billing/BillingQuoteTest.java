package com.miroir.domain.billing;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.domain.billing.model.*;

import org.junit.jupiter.api.Test;

import java.time.*;

class BillingQuoteTest {
    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");

    private SubscriptionCredits terms(
            String code, long paid, boolean paidDefined, long balance, long prepaid) {
        return new SubscriptionCredits(
                code,
                "active",
                NOW.plus(Duration.ofDays(15)),
                NOW.plus(Duration.ofDays(15)),
                NOW.minus(Duration.ofDays(15)),
                paid,
                paidDefined,
                balance,
                prepaid);
    }

    private BillingQuote quote(SubscriptionCredits terms, String code) {
        return BillingQuote.calculate(terms, BillingOffer.defaults(code), false, NOW, NOW);
    }

    @Test
    void upgradeCreditsOnlyTheUnusedHalfOfTheCurrentPlan() {
        var result = quote(terms("STARTER_A", 99000, true, 0, 0), "GROWTH");
        assertEquals(49500, result.proratedCredit());
        assertEquals(299500, result.payable());
        assertEquals(0, result.remainingCredit());
    }

    @Test
    void downgradeKeepsExcessCreditAndIncludesPrepaidRenewal() {
        var result = quote(terms("GROWTH", 349000, true, 4000, 99000), "STARTER_A");
        assertEquals(174500, result.proratedCredit());
        assertEquals(99000, result.prepaidRenewalCredit());
        assertEquals(0, result.payable());
        assertEquals(178500, result.remainingCredit());
    }

    @Test
    void renewingTheSamePlanDoesNotSpendItsPrepaidRenewalAgain() {
        var result = quote(terms("STARTER_A", 99000, true, 3000, 99000), "STARTER_A");
        assertEquals(0, result.proratedCredit());
        assertEquals(0, result.prepaidRenewalCredit());
        assertEquals(96000, result.payable());
    }

    @Test
    void expiredSubscriptionCanApplyPrepaidMoneyWithoutProrating() {
        var state =
                new SubscriptionCredits(
                        "STARTER_A",
                        "active",
                        NOW.minusSeconds(1),
                        NOW.minusSeconds(1),
                        NOW.minus(Duration.ofDays(30)),
                        99000,
                        true,
                        0,
                        199000);
        var result = quote(state, "GROWTH");
        assertEquals(0, result.proratedCredit());
        assertEquals(199000, result.prepaidRenewalCredit());
        assertEquals(150000, result.payable());
    }

    @Test
    void absentAmountPaidUsesCatalogPriceWhileExplicitNullMeansZero() {
        assertEquals(49500, quote(terms("STARTER_A", 0, false, 0, 0), "GROWTH").proratedCredit());
        assertEquals(0, quote(terms("STARTER_A", 0, true, 0, 0), "GROWTH").proratedCredit());
    }

    @Test
    void legacyTextExpiryKeepsItsExistingProrationRule() {
        var state =
                new SubscriptionCredits(
                        "STARTER_A",
                        "active",
                        NOW.plus(Duration.ofDays(15)),
                        null,
                        null,
                        99000,
                        true,
                        4000,
                        0);
        var result = quote(state, "GROWTH");
        assertEquals(0, result.proratedCredit());
        assertEquals(345000, result.payable());
    }

    @Test
    void adminGrantPreservesUnusedValueAsCredit() {
        var result =
                BillingQuote.calculate(
                        terms("STARTER_A", 99000, true, 3000, 199000),
                        BillingOffer.defaults("STARTER_A").grant(),
                        true,
                        NOW,
                        NOW);
        assertEquals(0, result.payable());
        assertEquals(251500, result.remainingCredit());
    }

    @Test
    void negativeBalancesAreNeverAppliedAsCredits() {
        var result = quote(terms("STARTER_A", 0, true, -4000, -99000), "GROWTH");
        assertEquals(0, result.existingCredit());
        assertEquals(0, result.prepaidRenewalCredit());
        assertEquals(349000, result.payable());
    }
}
