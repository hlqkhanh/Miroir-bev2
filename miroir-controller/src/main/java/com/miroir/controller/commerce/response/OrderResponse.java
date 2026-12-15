package com.miroir.controller.commerce.response;

import com.miroir.controller.billing.response.PaymentProofResponse;
import com.miroir.controller.billing.response.PaymentSnapshotResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class OrderResponse extends ResponseDto {
    public String _id;
    public String createdAt;
    public String deliveredAt;
    public String id;
    public List<OrderItemResponse> items;
    public String orderCode;
    public String orderStatus;
    public String paymentStatus;
    public String shopId;
    public String updatedAt;
    public String userId;
    public String billingCycleIdSnapshot;
    public String checkoutIdempotencyKey;
    public Number commissionRateSnapshot;
    public OrderDiscountResponse discount;
    public Number discountAmount;
    public String expiresAt;
    public String inventoryRestockedAt;
    public String ownerIdSnapshot;
    public String paymentDueAt;
    public String paymentMethod;
    public PaymentProofResponse paymentProof;
    public PaymentSnapshotResponse paymentSnapshot;
    public String previousStatusBeforeCancelRequest;
    public OrderRecipientResponse recipient;
    public OrderRefundResponse refund;
    public Number shippingFee;
    public String shippingProvider;
    public String shippingServiceId;
    public String shippingServiceName;
    public OrderShopSnapshotResponse shopSnapshot;
    public List<OrderStatusHistoryResponse> statusHistory;
    public Number subtotal;
    public Number total;
    public String transferContent;
    public String transferReportedAt;
    public String confirmedAt;
    public String paymentRejectionReason;
    public String billingSyncNeededAt;
    public String paidAt;
}
