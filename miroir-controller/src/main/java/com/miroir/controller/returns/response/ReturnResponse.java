package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.EvidenceImageResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ReturnResponse extends ResponseDto {
    public String _id;
    public List<EvidenceImageResponse> attachments;
    public String createdAt;
    public String disputeId;
    public List<ReturnHistoryResponse> history;
    public String id;
    public String inventoryRestockedAt;
    public List<ReturnItemResponse> items;
    public String orderCode;
    public String orderId;
    public ReturnOrderSnapshotResponse orderSnapshot;
    public String reason;
    public String reasonCode;
    public ReturnReceiptResponse receipt;
    public ReturnRefundResponse refund;
    public ReturnRefundAccountResponse refundAccount;
    public Number refundAmount;
    public String returnInstructions;
    public ReturnShipmentResponse shipment;
    public String shopId;
    public String status;
    public String updatedAt;
    public String userId;
    public ReturnDecisionResponse decision;
    public ReturnAdminDecisionResponse adminDecision;
}
