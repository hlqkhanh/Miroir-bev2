package com.miroir.application.commerce;

import static com.miroir.application.shared.ApiFailure.require;

import com.miroir.application.commerce.query.OrderFilterQuery;
import com.miroir.application.commerce.usecase.*;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.media.EvidenceImage;
import com.miroir.application.notification.NotificationSupport;

import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/** Coordinates typed lifecycle commands, evidence and API projections. */
public class OrderSupport {
    private final OrderEvidencePort evidence;
    private final OrderMaintenancePort maintenance;
    private final IdentitySupport identity;
    private final NotificationSupport notifications;
    private final OrderCommandContext commands;
    private final OrderViewPort views;
    private final NotifyOverdueTransferUseCase notifyOverdueTransfer;
    private final ExpireAndNotifyOrderUseCase expireAndNotifyOrder;

    public OrderSupport(
            IdentitySupport identity,
            NotificationSupport notifications,
            OrderCommandContext commands,
            OrderViewPort views,
            OrderMaintenancePort maintenance,
            OrderEvidencePort evidence,
            NotifyOverdueTransferUseCase notifyOverdueTransfer,
            ExpireAndNotifyOrderUseCase expireAndNotifyOrder) {
        this.evidence = evidence;
        this.maintenance = maintenance;
        this.identity = identity;
        this.notifications = notifications;
        this.commands = commands;
        this.views = views;
        this.notifyOverdueTransfer = notifyOverdueTransfer;
        this.expireAndNotifyOrder = expireAndNotifyOrder;
    }

    private OrderViewPort.View requireOrder(String actorId, boolean shop, String id) {
        var before =
                views.find(id, shop ? null : actorId, shop ? identity.ownerShopId(actorId) : null)
                        .orElse(null);
        require(before != null, 404, "Order was not found.");
        return before;
    }

    public Map<String, Object> get(String actorId, boolean shop, String id) {
        return views.presentation(requireOrder(actorId, shop, id));
    }

    public List<Map<String, Object>> list(String actorId, boolean shop, OrderFilterQuery query) {
        return views.list(
                shop ? null : actorId, shop ? identity.ownerShopId(actorId) : null, query);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> cancel(String userId, String id, String reason) {
        var before = requireOrder(userId, false, id);
        return views.changedView(
                before, new CancelOrderUseCase(commands).execute(id, userId, reason));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> transition(String ownerId, String id, String status, String reason) {
        var before = requireOrder(ownerId, true, id);
        var changed = new TransitionOrderUseCase(commands).execute(id, ownerId, status, reason);
        notifications.create(
                "customer",
                before.userId(),
                "order_status",
                "Cập nhật đơn hàng",
                before.orderCode() + ": " + status,
                id,
                null);
        return views.changedView(before, changed);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> decideCancellation(
            String ownerId, String id, boolean approved, String reason) {
        var before = requireOrder(ownerId, true, id);
        return views.changedView(
                before,
                new DecideOrderCancellationUseCase(commands)
                        .execute(id, ownerId, approved, reason));
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> reportTransfer(String userId, String id, EvidenceImage proof) {
        var before = requireOrder(userId, false, id);
        var changed = new ReportOrderTransferUseCase(commands).execute(id, userId);
        var response = views.changedView(before, changed);
        if (proof != null)
            response.put(
                    "paymentProof",
                    evidence.paymentProof(
                            id,
                            new OrderEvidencePort.PaymentProof(
                                    proof, userId, changed.updatedAt())));
        notifications.create(
                "shop",
                views.shopOwner(before.shopId()),
                "transfer_reported",
                "Khách đã báo chuyển khoản",
                before.orderCode() + " cần đối soát.",
                id,
                null);
        return response;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public Map<String, Object> payment(
            String ownerId, String id, String action, String reason, EvidenceImage proof) {
        var before = requireOrder(ownerId, true, id);
        var changed = new ChangeOrderPaymentUseCase(commands).execute(id, ownerId, action, reason);
        var response = views.changedView(before, changed);
        if ("mark_refunded".equals(action))
            response.put(
                    "refund",
                    evidence.refundProof(
                            id,
                            new OrderEvidencePort.RefundProof(
                                    reason.trim(), proof, ownerId, changed.updatedAt())));
        notifications.create(
                "customer",
                before.userId(),
                "payment_" + changed.payment().wire(),
                "Cập nhật thanh toán",
                before.orderCode() + ": " + changed.payment().wire(),
                id,
                null);
        return response;
    }

    public int expire() {
        var now = Instant.now();
        var candidates = maintenance.expiredOrderIds(now);
        for (var candidate : candidates) expireAndNotifyOrder.execute(candidate);
        for (String id : maintenance.overdueTransferIds(now))
            notifyOverdueTransfer.execute(id, now);
        return candidates.size();
    }
}
