package com.miroir.application.returns;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;

import com.miroir.application.commerce.OrderEvidencePort;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.media.EvidenceImage;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.returns.command.*;
import com.miroir.application.returns.query.CaseFilterQuery;
import com.miroir.application.returns.usecase.*;
import com.miroir.application.shared.DomainFailures;
import com.miroir.domain.returns.ReturnPolicy;
import com.miroir.domain.returns.model.*;
import com.miroir.domain.shared.Money;

import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
import java.time.*;
import java.util.*;

public class ReturnSupport {
    private final ReturnQueries queries;
    private final OrderEvidencePort evidence;
    private final DisputeCommandContext disputeCommands;
    private final ReturnCommandContext commands;
    private final ReturnDetailsPort details;
    private final CreateReturnUseCase createReturn;
    private final CreateDisputeUseCase createDispute;
    private final IdentitySupport identity;
    private final NotificationSupport notifications;

    public ReturnSupport(
            ReturnQueries queries,
            IdentitySupport identity,
            NotificationSupport notifications,
            ReturnCommandContext commands,
            ReturnDetailsPort details,
            DisputeCommandContext disputeCommands,
            OrderEvidencePort evidence,
            CreateReturnUseCase createReturn,
            CreateDisputeUseCase createDispute) {
        this.queries = queries;
        this.identity = identity;
        this.notifications = notifications;
        this.commands = commands;
        this.details = details;
        this.disputeCommands = disputeCommands;
        this.evidence = evidence;
        this.createReturn = createReturn;
        this.createDispute = createDispute;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private ReturnQueries.Case requireCase(String actor, boolean shop, String id) {
        var request = queries.find(id).orElse(null);
        require(
                request != null
                        && (shop
                                ? Objects.equals(request.shopId(), identity.ownerShopId(actor))
                                : Objects.equals(request.userId(), actor)),
                404,
                "Return request was not found.");
        return request;
    }

    public Map<String, Object> scoped(String actor, boolean shop, String id) {
        return queries.presentation(requireCase(actor, shop, id));
    }

    public List<Map<String, Object>> list(String actor, boolean shop, CaseFilterQuery query) {
        return queries.list(
                shop ? null : actor,
                shop ? identity.ownerShopId(actor) : null,
                shop ? text(query.status()) : "");
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> create(
            String userId,
            String orderId,
            List<ReturnLineInput> selection,
            String reason,
            String reasonCode,
            ReturnFormCommand bank,
            List<EvidenceImage> attachments) {
        var order = queries.order(orderId, userId).orElse(null);
        require(order != null, 404, "Order was not found.");
        var now = Instant.now();
        DomainFailures.translate(
                () -> {
                    ReturnRequest.validateOrder(
                            order.orderStatus(), order.paymentStatus(), order.deliveredAt(), now);
                    return null;
                });
        require(!reason.isBlank(), 400, "Return reason is required.");
        require(attachments.size() <= 3, 400, "A maximum of three return images is allowed.");
        require(
                List.of(
                                text(bank.bankName()),
                                text(bank.accountNumber()),
                                text(bank.accountHolder()))
                        .stream()
                        .allMatch(v -> !v.trim().isBlank()),
                400,
                "Refund bank name, account number and account holder are required.");
        require(!selection.isEmpty(), 400, "Select at least one product to return.");
        var reserved = queries.reservedQuantities(orderId);
        var seen = new HashSet<String>();
        var snapshots = new ArrayList<ReturnPlacement.Item>();
        var lines = new ArrayList<ReturnLine>();
        var limits = new ArrayList<ReturnDraft.Selection>();
        for (var row : selection) {
            String variant = text(row.variantId()).trim();
            double value = numberValue(row.quantity());
            require(
                    !variant.isBlank() && value >= 1 && value == Math.rint(value),
                    400,
                    "Each return item needs a product variant and positive quantity.");
            require(seen.add(variant), 400, "Duplicate return product variant.");
            long quantity = (long) value, used = reserved.getOrDefault(variant, 0L);
            var source =
                    order.items().stream()
                            .filter(x -> variant.equals(x.variantId()))
                            .findFirst()
                            .orElse(null);
            require(
                    source != null && quantity + used <= source.quantity(),
                    409,
                    "Return quantity exceeds the remaining quantity of an order item.");
            long amount =
                    Math.multiplyExact(source.priceAmount(), quantity)
                            - ReturnPolicy.discount(
                                    order.discount(), source.purchased(), quantity, used);
            limits.add(new ReturnDraft.Selection(variant, quantity, used, source.quantity(), true));
            lines.add(
                    new ReturnLine(text(source.productId()), variant, quantity, new Money(amount)));
            snapshots.add(
                    new ReturnPlacement.Item(
                            source.productId(),
                            variant,
                            source.name(),
                            source.imageUrl(),
                            source.sku(),
                            source.color(),
                            source.size(),
                            quantity,
                            source.unitPrice(),
                            amount));
        }
        String requestId = id();
        String code =
                Set.of("size_or_fit", "damaged", "wrong_item", "other").contains(reasonCode)
                        ? reasonCode
                        : "other";
        var draft =
                new ReturnDraft(
                        requestId,
                        orderId,
                        userId,
                        text(order.shopId()),
                        order.orderStatus(),
                        order.paymentStatus(),
                        order.deliveredAt(),
                        reason,
                        attachments.size(),
                        text(bank.bankName()),
                        text(bank.accountNumber()),
                        text(bank.accountHolder()),
                        lines,
                        limits,
                        now);
        var placement =
                new ReturnPlacement(
                        order.orderCode(),
                        order.paymentStatus(),
                        order.deliveredAt(),
                        order.shopName(),
                        snapshots,
                        reason.trim(),
                        code,
                        attachments,
                        new ReturnPlacement.RefundAccount(
                                text(bank.bankName()).trim(),
                                text(bank.accountNumber()).trim(),
                                text(bank.accountHolder()).trim()));
        var response = createReturn.execute(draft, placement);
        notifications.create(
                "shop",
                queries.shopOwner(order.shopId()),
                "return_requested",
                "Yêu cầu trả hàng mới",
                order.orderCode() + " có yêu cầu trả hàng mới.",
                orderId,
                null);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> decide(
            String owner, String id, boolean approved, String reason, String instructions) {
        var before = requireCase(owner, true, id);
        var now = Instant.now();
        var root =
                new DecideReturnUseCase(commands)
                        .execute(id, owner, approved, reason, instructions, now);
        var decision = new ReturnDetails.Decision(approved, reason.trim(), owner, now);
        details.apply(id, decision);
        notifications.create(
                "customer",
                before.userId(),
                "return_decided",
                approved ? "Yêu cầu trả hàng được duyệt" : "Yêu cầu trả hàng bị từ chối",
                before.orderCode() + ": " + reason.trim(),
                before.orderId(),
                null);
        return queries.changedPresentation(before, root, decision);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> shipment(
            String user, String id, String tracking, List<EvidenceImage> images) {
        var before = requireCase(user, false, id);
        var now = Instant.now();
        var root =
                new SubmitReturnShipmentUseCase(commands)
                        .execute(id, user, tracking, images.size(), now);
        var shipment = new ReturnDetails.Shipment(tracking.trim(), images, now);
        details.apply(id, shipment);
        notifications.create(
                "shop",
                queries.shopOwner(before.shopId()),
                "return_shipped",
                "Khách đã gửi hàng trả",
                before.orderCode() + " có biên lai gửi trả mới.",
                before.orderId(),
                null);
        return queries.changedPresentation(before, root, shipment);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> receive(String owner, String id) {
        var before = requireCase(owner, true, id);
        var now = Instant.now();
        var root = new ReceiveReturnUseCase(commands).execute(id, owner, now);
        var receipt = new ReturnDetails.Receipt(owner, now);
        details.apply(id, receipt);
        notifications.create(
                "customer",
                before.userId(),
                "return_received",
                "Shop đã nhận hàng trả",
                before.orderCode() + " đang chờ hoàn tiền.",
                before.orderId(),
                null);
        return queries.changedPresentation(before, root, receipt);
    }

    public record RefundResult(String orderId, Map<String, Object> presentation) {}

    @Transactional(transactionManager = "mongoTransactionManager")
    public RefundResult refund(String owner, String id, String note, EvidenceImage proof) {
        var before = requireCase(owner, true, id);
        var now = Instant.now();
        var root =
                new ConfirmReturnRefundUseCase(commands)
                        .execute(id, owner, note, proof != null, now);
        var refund =
                new ReturnDetails.Refund(before.refundAmount(), note.trim(), proof, owner, now);
        details.apply(id, refund);
        evidence.requestBillingSync(before.orderId(), now);
        long amount = before.refundAmount() == null ? 0 : before.refundAmount().longValue();
        notifications.create(
                "customer",
                before.userId(),
                "return_refunded",
                "Đã hoàn tiền",
                before.orderCode()
                        + ": "
                        + NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"))
                                .format(amount)
                        + "đ",
                before.orderId(),
                null);
        return new RefundResult(
                before.orderId(), queries.changedPresentation(before, root, refund));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> escalate(String user, String id, String message) {
        var before = requireCase(user, false, id);
        var now = Instant.now();
        boolean overdue =
                "requested".equals(before.status())
                        && before.createdAt() != null
                        && Duration.between(before.createdAt(), now).toMillis() >= 72 * 3600000L;
        require(
                "rejected".equals(before.status()) || overdue,
                409,
                "This return can only be escalated after rejection or 72 hours without a shop"
                    + " decision.");
        String disputeId = id();
        var state =
                new Dispute.State(
                        disputeId,
                        before.orderId(),
                        user,
                        before.shopId(),
                        "return_request",
                        "under_review",
                        now,
                        now);
        var initial =
                new Dispute.Message(
                        id(),
                        "customer",
                        user,
                        message.isBlank() ? "Customer escalated return request." : message.trim(),
                        List.of(),
                        now);
        var response =
                createDispute.execute(
                        state, initial, new DisputePlacement(before.orderCode(), id, List.of()));
        new EscalateReturnUseCase(commands).execute(id, user, message, now);
        details.apply(id, new ReturnDetails.Escalation(disputeId));
        notifications.create(
                "shop",
                queries.shopOwner(before.shopId()),
                "return_disputed",
                "Tranh chấp trả hàng",
                before.orderCode() + " đã được chuyển admin xử lý.",
                before.orderId(),
                disputeId);
        notifications.create(
                "admin",
                null,
                "return_disputed",
                "Tranh chấp trả hàng",
                before.orderCode() + " cần xử lý.",
                before.orderId(),
                disputeId);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> adminDecide(
            String admin, String id, boolean approved, String reason, String instructions) {
        var before = queries.find(id).orElse(null);
        require(before != null, 404, "Return request was not found.");
        var now = Instant.now();
        var root =
                new AdminDecideReturnUseCase(commands)
                        .execute(id, admin, approved, reason, instructions, now);
        var decision = new ReturnDetails.AdminDecision(approved, reason.trim(), admin, now);
        details.apply(id, decision);
        if (before.disputeId() != null)
            new UpdateDisputeUseCase(disputeCommands)
                    .execute(before.disputeId(), admin, "resolved", reason, null, now, true);
        notifications.create(
                "customer",
                before.userId(),
                "return_admin_decision",
                "Admin đã xử lý yêu cầu trả hàng",
                before.orderCode() + ": " + reason.trim(),
                before.orderId(),
                before.disputeId() == null ? "" : before.disputeId());
        return queries.changedPresentation(before, root, decision);
    }
}
