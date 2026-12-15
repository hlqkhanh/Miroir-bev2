package com.miroir.application.returns;

import static com.miroir.application.shared.ApiFailure.require;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.returns.command.DisputeEditCommand;
import com.miroir.application.returns.query.CaseFilterQuery;
import com.miroir.application.returns.usecase.*;
import com.miroir.application.shared.DomainFailures;
import com.miroir.domain.returns.model.Dispute;

import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

public class DisputeSupport {
    private final DisputeQueries queries;
    private final DisputeCommandContext commands;
    private final IdentitySupport identity;
    private final NotificationSupport notifications;
    private final CreateDisputeUseCase createDispute;

    public DisputeSupport(
            DisputeQueries queries,
            IdentitySupport identity,
            NotificationSupport notifications,
            DisputeCommandContext commands,
            CreateDisputeUseCase createDispute) {
        this.queries = queries;
        this.commands = commands;
        this.identity = identity;
        this.notifications = notifications;
        this.createDispute = createDispute;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private DisputeQueries.Case requireCase(String role, String actorId, String id) {
        var dispute = queries.find(id).orElse(null);
        require(dispute != null, 404, "Dispute was not found.");
        if ("customer".equals(role))
            require(actorId.equals(dispute.userId()), 404, "Dispute was not found.");
        if ("shop".equals(role))
            require(
                    identity.ownerShopId(actorId).equals(dispute.shopId()),
                    404,
                    "Dispute was not found.");
        return dispute;
    }

    public Map<String, Object> scoped(String role, String actorId, String disputeId) {
        return queries.presentation(requireCase(role, actorId, disputeId));
    }

    public List<Map<String, Object>> list(String role, String actorId, CaseFilterQuery query) {
        String shopId = "shop".equals(role) ? identity.ownerShopId(actorId) : null;
        String orderCode =
                text(query.search()).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return queries.list(
                role,
                actorId,
                shopId,
                text(query.status()),
                text(query.search()).isBlank() ? null : orderCode);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> create(
            String userId, String orderId, String message, List<Dispute.Attachment> attachments) {
        var order = queries.refundOrder(orderId, userId).orElse(null);
        require(order != null, 404, "Order was not found.");
        var now = Instant.now();
        DomainFailures.translate(
                () -> {
                    Dispute.requireRefundEligible(order.paymentStatus(), order.pendingAt(), now);
                    return null;
                });
        require(
                !queries.activeRefundDispute(orderId),
                409,
                "An active refund dispute already exists for this order.");
        String id = UUID.randomUUID().toString();
        var state =
                new Dispute.State(
                        id,
                        orderId,
                        userId,
                        order.shopId(),
                        "refund_not_received",
                        "open",
                        now,
                        now);
        var entry = message("customer", userId, message, attachments, now);
        var result =
                createDispute.execute(
                        state, entry, new DisputePlacement(order.orderCode(), null, attachments));
        notifications.create(
                "shop",
                queries.shopOwner(order.shopId()),
                "dispute_created",
                "Khiếu nại hoàn tiền",
                order.orderCode() + " có khiếu nại mới.",
                orderId,
                id);
        notifications.create(
                "admin",
                null,
                "dispute_created",
                "Khiếu nại mới",
                order.orderCode() + " cần theo dõi.",
                orderId,
                id);
        // Create omits BSON identity; detail/list historically include it.
        var response = new LinkedHashMap<>(result);
        response.remove("_id");
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> reply(
            String role,
            String actorId,
            String disputeId,
            String message,
            List<Dispute.Attachment> attachments) {
        DomainFailures.translate(
                () -> {
                    Dispute.validateReply(message, attachments.size());
                    return null;
                });
        var before = requireCase(role, actorId, disputeId);
        require(
                !Arrays.asList("resolved", "closed").contains(before.status()),
                409,
                "Dispute is closed.");
        var entry = message(role, actorId, message, attachments, Instant.now());
        var root = new ReplyDisputeUseCase(commands).execute(disputeId, entry);
        String target = "customer".equals(role) ? "shop" : "customer";
        String targetId =
                "shop".equals(target) ? queries.shopOwner(before.shopId()) : before.userId();
        notifications.create(
                target,
                targetId,
                "dispute_reply",
                "Phản hồi khiếu nại",
                before.orderCode() + " có phản hồi mới.",
                before.orderId(),
                disputeId);
        return queries.replyPresentation(before, entry, root.status());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> update(
            String adminId,
            String disputeId,
            DisputeEditCommand command,
            List<Dispute.Attachment> attachments) {
        String status = text(command.status());
        DomainFailures.translate(
                () -> {
                    Dispute.validateStatus(status);
                    return null;
                });
        var before = requireCase("admin", adminId, disputeId);
        var now = Instant.now();
        Dispute.Message entry = null;
        if (!text(command.message()).isBlank() || !attachments.isEmpty())
            entry = message("admin", adminId, text(command.message()), attachments, now);
        new UpdateDisputeUseCase(commands)
                .execute(disputeId, adminId, status, command.resolution(), entry, now, false);
        notifications.create(
                "customer",
                before.userId(),
                "dispute_status",
                "Cập nhật khiếu nại",
                before.orderCode() + ": " + status,
                before.orderId(),
                disputeId);
        notifications.create(
                "shop",
                queries.shopOwner(before.shopId()),
                "dispute_status",
                "Admin cập nhật khiếu nại",
                before.orderCode() + ": " + status,
                before.orderId(),
                disputeId);
        return queries.presentation(queries.find(disputeId).orElseThrow());
    }

    private Dispute.Message message(
            String role,
            String actor,
            String text,
            List<Dispute.Attachment> attachments,
            Instant now) {
        return new Dispute.Message(
                UUID.randomUUID().toString(), role, actor, text.trim(), attachments, now);
    }
}
