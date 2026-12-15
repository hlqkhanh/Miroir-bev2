package com.miroir.application.billing;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.shared.*;
import com.miroir.domain.billing.*;

import java.util.*;

public class BillingSupport {

    public com.miroir.application.billing.model.BillingAccount activeAccount(String ownerId) {
        var before = queries.account(ownerId).orElse(null);
        return before == null || !"active".equals(before.status()) ? null : account(ownerId);
    }

    private final NotificationSupport notifications;

    private final BillingCommands commands;

    public BillingSupport(
            NotificationSupport notifications, BillingCommands commands, BillingQueries queries) {
        this.commands = commands;
        this.notifications = notifications;
        this.queries = queries;
    }

    public List<Map<String, Object>> plans() {
        return offers().stream().map(queries::planPresentation).toList();
    }

    public Map<String, Object> plan(String code) {
        return queries.planPresentation(offer(code));
    }

    public Map<String, Object> profile(String ownerId) {
        return queries.profilePresentation(account(ownerId));
    }

    public List<Map<String, Object>> invoices(String ownerId) {
        return queries.invoicePresentations(ownerId);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> invoice(String ownerId, String cycleId, Date now, List<?> include) {
        {
            var issued =
                    commands.invoice.execute(
                            ownerId,
                            cycleId,
                            include == null
                                    ? null
                                    : include.stream()
                                            .map(com.miroir.domain.shared.Values::str)
                                            .toList(),
                            now.toInstant());
            if (issued.isEmpty()) return null;
            var invoice = issued.get();
            String money =
                    java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"))
                            .format(invoice.amount().amount());
            notifications.create(
                    "shop",
                    ownerId,
                    "billing_invoice",
                    "Hóa đơn phí phát sinh",
                    "Hóa đơn " + money + "đ cần thanh toán trong 7 ngày.",
                    null,
                    null);
            return commands.views.invoice(invoice.id());
        }
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Date activate(String paymentId, Map<String, Object> raw) {
        {
            var expiry =
                    commands.activate.execute(
                            paymentId,
                            (owner, cycle, at) -> invoice(owner, cycle, Date.from(at), null));
            if (expiry == null) return null;
            commands.paymentDocuments.paymentReceived(paymentId, raw);
            return Date.from(expiry);
        }
    }

    public void assertTryOn(String shopId) {
        var shop =
                queries.shop(shopId).filter(value -> "active".equals(value.status())).orElse(null);
        require(shop != null, 403, "Shop is inactive.");
        var owner = account(shop.ownerId());
        commands.eligibility.execute(owner.id(), "Shop Try-On is unavailable.");
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void registerTask(String taskId, String shopId, String productId, String userId) {
        var shop = queries.shop(shopId).orElse(null);
        if (shop == null) return;
        var owner = account(shop.ownerId());
        commands.register.execute(taskId, shopId, productId, userId, owner.id());
    }

    public void settleTask(String taskId, long imageCount) {
        commands.settle.execute(taskId, imageCount);
    }

    public void commission(String orderId) {
        commands.commission.execute(orderId);
    }

    public void markInvoicePaid(String id, long orderCode) {
        commands.paid.execute(id, orderCode);
    }

    public Optional<String> remindCycle(String id, Date now) {
        return commands.remind.execute(id, now.toInstant());
    }

    public void closeExpiredCycle(String id, Date now) {
        commands.close.execute(
                id,
                now.toInstant(),
                (owner, cycle, time) -> invoice(owner, cycle, Date.from(time), null));
    }

    public Optional<String> markOverdue(String id, Date now) {
        return commands.overdue.execute(id, now.toInstant());
    }

    private final BillingQueries queries;

    public List<com.miroir.domain.billing.model.BillingOffer> offers() {
        return List.of("STARTER_A", "STARTER_B", "GROWTH").stream()
                .map(
                        code -> {
                            var base = com.miroir.domain.billing.model.BillingOffer.defaults(code);
                            var override = queries.planOverride(code);
                            return base.override(
                                    override.name(),
                                    override.description(),
                                    override.features(),
                                    override.amount());
                        })
                .toList();
    }

    public com.miroir.domain.billing.model.BillingOffer offer(String code) {
        String normalized = SubscriptionPolicy.normalize(code);
        return offers().stream()
                .filter(offer -> normalized.equals(offer.code()))
                .findFirst()
                .orElse(null);
    }

    public com.miroir.application.billing.model.BillingAccount account(String ownerId) {
        var account = queries.account(ownerId).orElse(null);
        if (account == null) return null;
        if (!com.miroir.domain.billing.model.LegacySubscription.isLegacyPlan(
                account.credits().planCode())) return account;
        commands.migrateLegacy.execute(ownerId);
        return queries.account(ownerId).orElse(account);
    }

    public com.miroir.domain.billing.model.BillingQuote quote(
            com.miroir.application.billing.model.BillingAccount account,
            com.miroir.domain.billing.model.BillingOffer offer,
            boolean force,
            java.time.Instant now) {
        return com.miroir.domain.billing.model.BillingQuote.calculate(
                account.credits(), offer, force, now, java.time.Instant.now());
    }

    public Map<String, Object> quotePresentation(String ownerId, String code) {
        var offer = offer(code);
        require(offer != null, 404, "Plan not found.");
        return queries.quotePresentation(
                quote(account(ownerId), offer, false, java.time.Instant.now()));
    }
}
