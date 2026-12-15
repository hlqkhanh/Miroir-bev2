package com.miroir.infrastructure.mongo.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.domain.billing.model.*;

import java.util.*;

/** Mapping at the persistence/presentation boundary; business calculations use typed models. */
public final class BillingDocuments {
    private BillingDocuments() {}

    public static Map<String, Object> offer(BillingOffer plan) {
        if (plan == null) return null;
        var result =
                m(
                        "code",
                        plan.code(),
                        "accountType",
                        plan.accountType(),
                        "name",
                        plan.name(),
                        "description",
                        plan.description(),
                        "amount",
                        plan.amount(),
                        "durationMonths",
                        plan.durationMonths(),
                        "durationDays",
                        plan.durationDays(),
                        "commissionRate",
                        plan.commissionRate(),
                        "tryOnQuota",
                        plan.tryOnQuota(),
                        "overagePrice",
                        plan.overagePrice(),
                        "tier",
                        plan.tier(),
                        "features",
                        plan.features(),
                        "trialEnabled",
                        false,
                        "defaultAmount",
                        plan.defaultAmount(),
                        "defaultDurationDays",
                        plan.defaultDurationDays());
        if (plan.catalogAmount() != null) result.put("catalogAmount", plan.catalogAmount());
        return result;
    }

    public static BillingOffer offer(Map<String, Object> value) {
        return new BillingOffer(
                text(value, "code"),
                text(value, "accountType"),
                text(value, "name"),
                text(value, "description"),
                number(value.get("amount")),
                (int) number(value.get("durationMonths")),
                (int) number(value.get("durationDays")),
                com.miroir.domain.catalog.ProductPolicy.numberValue(value.get("commissionRate")),
                number(value.get("tryOnQuota")),
                number(value.get("overagePrice")),
                text(value, "tier"),
                arr(value.get("features")).stream()
                        .map(com.miroir.domain.shared.Values::str)
                        .toList(),
                false,
                number(value.get("defaultAmount")),
                (int) number(value.get("defaultDurationDays")),
                value.get("catalogAmount") == null ? null : number(value.get("catalogAmount")));
    }

    public static Map<String, Object> quote(BillingQuote quote) {
        if (quote == null) return null;
        return m(
                "planCode",
                quote.planCode(),
                "oldPlanCode",
                quote.oldPlanCode(),
                "planAmount",
                quote.planAmount(),
                "proratedCredit",
                quote.proratedCredit(),
                "existingCredit",
                quote.existingCredit(),
                "prepaidRenewalCredit",
                quote.prepaidRenewalCredit(),
                "appliedCredit",
                quote.appliedCredit(),
                "payable",
                quote.payable(),
                "remainingCredit",
                quote.remainingCredit(),
                "quotedAt",
                Date.from(quote.quotedAt()));
    }
}
