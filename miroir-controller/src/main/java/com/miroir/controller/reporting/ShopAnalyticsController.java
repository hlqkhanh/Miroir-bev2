package com.miroir.controller.reporting;

import com.miroir.application.identity.model.AccountSnapshot;
import com.miroir.application.reporting.ShopAnalyticsSupport;
import com.miroir.controller.reporting.response.InsightsResultInsightResponse;
import com.miroir.controller.reporting.response.ShopAnalyticsResponse;
import com.miroir.controller.reporting.response.ShopDashboardResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.SubscriptionRequiredException;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.domain.billing.SubscriptionPolicy;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Set;

@RestController
@RequestMapping("/api/shops/me")
public class ShopAnalyticsController {

    private final ShopAnalyticsSupport analytics;

    private final ResponseMapper responses;

    public ShopAnalyticsController(
        ShopAnalyticsSupport analytics,
        ResponseMapper responses
    ) {
        this.analytics = analytics;
        this.responses = responses;
    }

    private boolean active(AccountSnapshot owner) {
        return owner.subscription().active(Instant.now());
    }

    private boolean growth(AccountSnapshot owner) {
        return active(owner)
                && "GROWTH".equals(SubscriptionPolicy.normalize(owner.subscription().planCode()));
    }

    @GetMapping("/analytics")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopAnalyticsResponse> analytics(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "30d") String range
    ) {
        var owner = principal.account();
        if (!active(owner)) throw new SubscriptionRequiredException(false);
        var result = responses.read(
            analytics.analytics(owner.id(), range),
            ShopAnalyticsResponse.class
        );
        if (!growth(owner)) result.fieldsPresent(Set.of("range", "shop", "summary", "timeSeries"));
        return ResultUtil.data(result);
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopDashboardResponse> dashboard(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "30d") String range
    ) {
        var owner = principal.account();
        if (!active(owner)) throw new SubscriptionRequiredException(false);
        var result = responses.read(
            analytics.dashboard(owner.id(), range),
            ShopDashboardResponse.class
        );
        if (!growth(owner)) {
            result.fieldsPresent(Set.of("range", "shop", "tier", "summary", "inventoryHealth"));
            result.tier = "basic";
            result.summary.fieldsPresent(Set.of("totalOrders", "collectedRevenue"));
        } else {
            result.tier = "PRO_INSIGHT".equals(owner.subscription().planCode()) ? "pro" : "growth";
            result.includeFields("tier");
        }
        return ResultUtil.data(result);
    }

    @GetMapping("/insights")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<InsightsResultInsightResponse> insights(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "30d") String range
    ) {
        var owner = principal.account();
        if (!growth(owner)) throw new SubscriptionRequiredException(true);
        var insightsResultInsightData = analytics.insights(owner.id(), range);
        InsightsResultInsightResponse insightsResultInsightResponse = responses.read(
            insightsResultInsightData,
            InsightsResultInsightResponse.class
        );
        return ResultUtil.data(insightsResultInsightResponse);
    }
}
