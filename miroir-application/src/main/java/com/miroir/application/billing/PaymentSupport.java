package com.miroir.application.billing;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.command.PaymentWebhookCommand;
import com.miroir.application.billing.model.*;
import com.miroir.application.shared.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.shared.Money;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

public final class PaymentSupport {
    private final PaymentQueries queries;
    private final PaymentCheckoutCommands commands;
    private final BillingSupport billing;
    private final PaymentGateway gateway;
    private final ActivateInvoicePaymentUseCase invoiceActivation;
    private final String returnBase, cancelBase;
    private final SecureRandom random = new SecureRandom();

    public PaymentSupport(
            PaymentQueries queries,
            BillingSupport billing,
            PaymentGateway gateway,
            String returnBase,
            String cancelBase,
            PaymentCheckoutCommands commands,
            ActivateInvoicePaymentUseCase invoiceActivation) {
        this.queries = queries;
        this.billing = billing;
        this.gateway = gateway;
        this.returnBase = returnBase;
        this.cancelBase = cancelBase;
        this.commands = commands;
        this.invoiceActivation = invoiceActivation;
    }

    private long orderCode() {
        return Long.parseLong(
                (System.currentTimeMillis() % 10000000000L)
                        + String.valueOf(10000 + random.nextInt(90000)));
    }

    private String url(String base, BillingAccount account, String plan, long code) {
        return base
                + "?orderCode="
                + code
                + "&accountType="
                + URLEncoder.encode(account.accountType(), StandardCharsets.UTF_8)
                + "&planCode="
                + URLEncoder.encode(plan, StandardCharsets.UTF_8);
    }

    private Map<String, Object> result(
            PaymentOrderView order, PaymentResponseUpdate changes, String checkoutUrl) {
        return m("order", queries.presentation(order, changes), "checkoutUrl", checkoutUrl);
    }

    public Map<String, Object> create(String ownerId, String planCode, String invoiceId) {
        var account = billing.account(ownerId);
        var plan = invoiceId == null ? billing.offer(planCode) : null;
        DomainFailures.translate(
                () -> {
                    PaymentCheckoutPolicy.planExists(invoiceId != null, plan != null);
                    return null;
                });
        if (plan != null)
            DomainFailures.translate(
                    () -> {
                        PaymentCheckoutPolicy.accountPlan(
                                plan.accountType(),
                                account.accountType(),
                                account.pendingRenewal(),
                                account.credits().planCode(),
                                plan.code());
                        return null;
                    });
        var invoice =
                invoiceId == null
                        ? null
                        : queries.payableInvoice(invoiceId, account.id()).orElse(null);
        require(invoiceId == null || invoice != null, 404, "Invoice is not payable.");
        var pending = queries.latestPending(account.id(), invoiceId).orElse(null);
        if (pending != null && !str(pending.checkoutUrl()).isBlank()) {
            var latest = PaymentSyncResult.unchanged(pending);
            try {
                latest = sync(pending);
            } catch (ApiFailure ignored) {
            }
            if ("pending".equals(latest.status()) || "paid".equals(latest.status())) {
                boolean same =
                        invoiceId != null
                                || Objects.equals(latest.order().state().planCode(), plan.code());
                String status = latest.status();
                DomainFailures.translate(
                        () -> {
                            PaymentCheckoutPolicy.reuse(same, status);
                            return null;
                        });
                return result(
                        latest.order(),
                        latest.changes(),
                        "pending".equals(status) ? latest.order().checkoutUrl() : null);
            }
        }
        var quote = plan == null ? null : billing.quote(account, plan, false, Instant.now());
        long amount = invoice == null ? quote.payable() : invoice.amount();
        boolean credit = plan != null && amount == 0;
        if (!credit) gateway.configured();
        Instant now = Instant.now();
        long code = orderCode();
        var state =
                new PaymentCheckout.State(
                        id(),
                        code,
                        account.id(),
                        account.accountType(),
                        invoice == null ? plan.code() : "INVOICE",
                        new Money(amount),
                        "pending",
                        invoiceId,
                        account.cycleId());
        var draft =
                new PaymentOrderDraft(
                        state,
                        plan,
                        quote,
                        invoice == null ? "plan:" + account.id() : "invoice:" + invoiceId,
                        null,
                        null,
                        !credit,
                        now,
                        now);
        PaymentOrderView order;
        try {
            order = commands.create(draft);
        } catch (RuntimeException failure) {
            if (failure.getMessage() != null && failure.getMessage().contains("E11000"))
                throw new ApiFailure(
                        409, "A checkout is already in progress. Please retry shortly.");
            throw failure;
        }
        if (credit) {
            billing.activate(order.id(), m("source", "credit"));
            return result(
                    order, new PaymentResponseUpdate("paid", null, null, false, null, null), null);
        }
        String description =
                invoice == null
                        ? plan.description()
                        : "MIROIR " + invoiceId.substring(0, Math.min(8, invoiceId.length()));
        try {
            var request =
                    new PaymentLinkRequest(
                            code,
                            amount,
                            description.substring(0, Math.min(25, description.length())),
                            url(returnBase, account, invoice == null ? planCode : "INVOICE", code),
                            url(cancelBase, account, invoice == null ? planCode : "INVOICE", code),
                            List.of(
                                    new PaymentLinkRequest.Item(
                                            invoice == null ? plan.name() : "MIROIR invoice",
                                            1,
                                            amount)),
                            account.email(),
                            account.name());
            var response = gateway.create(request);
            commands.link(order.id(), response);
            return result(
                    order,
                    new PaymentResponseUpdate(null, null, null, false, null, response),
                    response.checkoutUrl());
        } catch (RuntimeException failure) {
            commands.fail(order.id(), failure.getMessage(), null);
            throw failure;
        }
    }

    public Date activate(PaymentOrderView order, Map<String, Object> providerData) {
        if (order.state().invoiceId() != null) {
            invoiceActivation.execute(
                    order.state().invoiceId(), order.state().orderCode(), order.id(), providerData);
            return null;
        }
        if (order.plan() == null) {
            var owner = billing.account(order.state().accountId());
            var plan = billing.offer(order.state().planCode());
            require(
                    owner != null && plan != null,
                    500,
                    "Legacy payment plan could not be migrated.");
            commands.migrate(
                    order.id(),
                    new PaymentPlanMigration(
                            plan.priced(order.state().amount().amount(), null),
                            owner.cycleId(),
                            owner.credits().creditBalance()));
        }
        return billing.activate(order.id(), providerData);
    }

    public PaymentSyncResult sync(PaymentOrderView order) {
        if (order.paid()) return PaymentSyncResult.unchanged(order);
        var response = gateway.get(order.state().orderCode());
        String status = str(response.status()).toUpperCase(Locale.ROOT);
        if (new PaymentCheckout(order.state()).paidByProvider(status, response.receivedAmount())) {
            Date expiry = activate(order, response.providerData());
            return new PaymentSyncResult(
                    order,
                    new PaymentResponseUpdate(
                            "paid",
                            Instant.now(),
                            expiry == null ? null : expiry.toInstant(),
                            true,
                            response.providerData(),
                            null));
        }
        String mapped = PaymentCheckoutPolicy.providerStatus(status, order.state().status());
        if (!Objects.equals(mapped, order.state().status()))
            commands.status(order.id(), status, response.providerData());
        return new PaymentSyncResult(
                order,
                new PaymentResponseUpdate(
                        mapped, null, null, false, response.providerData(), null));
    }

    public Map<String, Object> status(String code) {
        var order =
                queries.byCode(number(code))
                        .orElseThrow(() -> new ApiFailure(404, "Payment order was not found."));
        var resolution = PaymentSyncResult.unchanged(order);
        if (List.of("pending", "failed").contains(order.state().status()))
            try {
                resolution = sync(order);
            } catch (ApiFailure failure) {
                System.getLogger(getClass().getName())
                        .log(
                                System.Logger.Level.WARNING,
                                "PayOS status sync failed: " + failure.getMessage());
            }
        return queries.publicStatus(resolution.order(), resolution.changes());
    }

    public Map<String, Object> webhook(PaymentWebhookCommand command) {
        var verified = gateway.verify(command);
        var order =
                queries.byCode(verified.orderCode())
                        .orElseThrow(() -> new ApiFailure(404, "Payment order was not found."));
        boolean already = order.paid();
        if (!already) {
            if (new PaymentCheckout(order.state())
                    .validWebhook(
                            Boolean.TRUE.equals(command.success()),
                            str(command.code()),
                            verified.code(),
                            verified.amount())) activate(order, verified.providerData());
            else commands.fail(order.id(), null, verified.providerData());
        }
        return m(
                "success",
                true,
                "message",
                "Webhook delivered.",
                "alreadyProcessed",
                already,
                "data",
                verified.providerData());
    }

    public Map<String, Object> grant(String ownerId, String code, String type, String adminId) {
        var decision = PaymentCheckoutPolicy.grant(type);
        require(
                decision != PaymentCheckoutPolicy.GrantDecision.INVALID,
                400,
                "Invalid grant type.");
        require(
                decision != PaymentCheckoutPolicy.GrantDecision.DISCONTINUED,
                410,
                "Chương trình dùng thử đã kết thúc. Vui lòng chọn gói trả phí để tiếp tục.");
        var owner = billing.activeAccount(ownerId);
        require(owner != null, 404, "An active shop owner is required.");
        var selected = billing.offer(code);
        require(selected != null, 404, "Plan not found.");
        require(
                !queries.hasPending(ownerId),
                409,
                "Complete or cancel the existing checkout before activating another plan.");
        var plan = selected.grant();
        Instant now = Instant.now();
        long orderCode = -1 - random.nextLong(999999999999L);
        var state =
                new PaymentCheckout.State(
                        id(),
                        orderCode,
                        ownerId,
                        "shop_owner",
                        plan.code(),
                        new Money(0),
                        "pending",
                        null,
                        owner.cycleId());
        var draft =
                new PaymentOrderDraft(
                        state,
                        plan,
                        billing.quote(owner, plan, true, now),
                        "plan:" + ownerId,
                        type,
                        adminId,
                        false,
                        now,
                        now);
        var order = commands.create(draft);
        try {
            var expiry = billing.activate(order.id(), m("source", type, "grantedBy", adminId));
            require(expiry != null, 409, "Plan activation did not complete.");
            return m(
                    "ownerId",
                    ownerId,
                    "planCode",
                    plan.code(),
                    "grantType",
                    type,
                    "startsAt",
                    Date.from(now),
                    "expiresAt",
                    expiry,
                    "suspended",
                    owner.suspended(),
                    "orderCode",
                    orderCode);
        } catch (RuntimeException failure) {
            commands.fail(order.id(), failure.getMessage(), null);
            throw failure;
        }
    }
}
