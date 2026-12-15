package com.miroir.controller.reporting;

import com.miroir.application.reporting.ShopAdviceSupport;
import com.miroir.controller.reporting.response.ShopAdviceResponse;
import com.miroir.controller.reporting.response.StrategyReportResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.SubscriptionRequiredException;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/shops/me")
public class ShopAdviceController {

    private final ShopAdviceSupport advice;

    private final ResponseMapper responses;

    public ShopAdviceController(
        ShopAdviceSupport advice,
        ResponseMapper responses
    ) {
        this.advice = advice;
        this.responses = responses;
    }

    private void requireGrowth(AuthenticatedAccount principal) {
        if (!principal.account().subscription().growth(Instant.now()))
            throw new SubscriptionRequiredException(true);
    }

    @GetMapping("/advice")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopAdviceResponse> advice(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "30d") String range
    ) {
        requireGrowth(principal);
        var shopAdviceData = advice.growth(principal.id(), range);
        ShopAdviceResponse shopAdviceResponse = responses.read(
            shopAdviceData,
            ShopAdviceResponse.class
        );
        return ResultUtil.data(shopAdviceResponse);
    }

    @GetMapping("/strategy")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<StrategyReportResponse> strategy(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        requireGrowth(principal);
        var cycleId = principal.account().subscription().cycleId();
        var strategyReportData = advice.strategy(principal.id(), cycleId == null ? "" : cycleId);
        StrategyReportResponse strategyReportResponse = responses.read(
            strategyReportData,
            StrategyReportResponse.class
        );
        return ResultUtil.data(strategyReportResponse);
    }
}
