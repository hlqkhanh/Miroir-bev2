package com.miroir.application.billing;

import com.miroir.application.billing.model.BillingAccount;
import com.miroir.domain.billing.model.BillingOffer;
import com.miroir.domain.billing.model.BillingQuote;

import java.util.*;

public interface BillingQueries {
    record PlanOverride(String name, String description, List<String> features, Long amount) {}

    record Shop(String id, String ownerId, String status) {}

    Optional<BillingAccount> account(String ownerId);

    Optional<Shop> shop(String shopId);

    PlanOverride planOverride(String code);

    Map<String, Object> planPresentation(BillingOffer offer);

    Map<String, Object> quotePresentation(BillingQuote quote);

    Map<String, Object> profilePresentation(BillingAccount account);

    List<Map<String, Object>> invoicePresentations(String ownerId);
}
