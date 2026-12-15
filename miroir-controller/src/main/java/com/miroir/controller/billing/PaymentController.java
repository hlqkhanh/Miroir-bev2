package com.miroir.controller.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.*;
import com.miroir.application.billing.command.PaymentCreationCommand;
import com.miroir.application.shared.*;
import com.miroir.controller.billing.dto.PaymentWebhookRequest;
import com.miroir.controller.billing.mapper.PaymentWebhookMapper;
import com.miroir.controller.billing.response.BillingQuoteResponse;
import com.miroir.controller.billing.response.GrantResponse;
import com.miroir.controller.billing.response.InvoiceResponse;
import com.miroir.controller.billing.response.PaymentCreationResponse;
import com.miroir.controller.billing.response.PaymentOrderResponse;
import com.miroir.controller.billing.response.PlanResponse;
import com.miroir.controller.billing.response.SubscriptionResponse;
import com.miroir.controller.billing.response.SubscriptionResultResponse;
import com.miroir.controller.billing.response.WebhookResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final BillingSupport billing;

    private final PaymentSupport payments;

    private final ResponseMapper responses;

    public PaymentController(
        BillingSupport billingSupport,
        PaymentSupport paymentSupport,
        ResponseMapper responseMapper
    ) {
        billing = billingSupport;
        payments = paymentSupport;
        responses = responseMapper;
    }

    @GetMapping("/plans")
    public ResultMessage<List<PlanResponse>> plans() {
        var planData = billing.plans();
        List<PlanResponse> planResponses = responses.list(planData, PlanResponse.class);
        return ResultUtil.data(planResponses);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<SubscriptionResultResponse> me(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        return ResultUtil.data(
            new SubscriptionResultResponse(
                "shop_owner",
                responses.read(billing.profile(principal.id()), SubscriptionResponse.class)
            )
        );
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<InvoiceResponse>> invoices(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var invoiceData = billing.invoices(principal.id());
        List<InvoiceResponse> invoiceResponses = responses.list(invoiceData, InvoiceResponse.class);
        return ResultUtil.data(invoiceResponses);
    }

    @GetMapping("/quote/{planCode}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<BillingQuoteResponse> quote(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String planCode
    ) {
        var billingQuoteData = billing.quotePresentation(principal.id(), planCode);
        BillingQuoteResponse billingQuoteResponse = responses.read(
            billingQuoteData,
            BillingQuoteResponse.class
        );
        return ResultUtil.data(billingQuoteResponse);
    }

    @PostMapping("/create")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<PaymentCreationResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody(required = false) PaymentCreationCommand requestInput
    ) {
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.billing.command.PaymentCreationCommand(
                                null, null)
                        : requestInput;
        var responsePayload = responses.payload(
            payments.create(
                principal.id(),
                str(requestCommand.planCode()).isBlank() ? "GROWTH" : str(requestCommand.planCode()),
                str(requestCommand.invoiceId()).isBlank() ? null : str(requestCommand.invoiceId())
            ),
            PaymentCreationResponse.class
        );
        return ResultUtil.data(responsePayload, 201);
    }

    @PostMapping("/trial")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<GrantResponse> trial(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody(required = false) PaymentCreationCommand requestInput
    ) {
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.billing.command.PaymentCreationCommand(
                                null, null)
                        : requestInput;
        var grantData = payments.grant(
            principal.id(),
            str(requestCommand.planCode()),
            "trial",
            null
        );
        GrantResponse grantResponse = responses.read(grantData, GrantResponse.class);
        return ResultUtil.data(grantResponse, 201);
    }

    @PostMapping("/payos-webhook")
    public ResultMessage<WebhookResponse> webhook(
        @RequestBody(required = false) PaymentWebhookRequest requestInput
    ) {
        return responses.result(
            payments.webhook(
                requestInput == null
                    ? new com.miroir.application.billing.command.PaymentWebhookCommand(
                        null,
                        null,
                        null,
                        null,
                        Map.of(),
                        Map.of()
                    )
                    : PaymentWebhookMapper.toCommand(requestInput)
            ),
            WebhookResponse.class,
            200
        );
    }

    @GetMapping("/status/{orderCode}")
    public ResultMessage<PaymentOrderResponse> status(@PathVariable String orderCode) {
        var paymentOrderData = payments.status(orderCode);
        PaymentOrderResponse paymentOrderResponse = responses.read(
            paymentOrderData,
            PaymentOrderResponse.class
        );
        return ResultUtil.data(paymentOrderResponse);
    }
}
