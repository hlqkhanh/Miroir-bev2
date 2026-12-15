package com.miroir.controller.returns.response;

import com.miroir.controller.commerce.response.OrderResponse;
import com.miroir.controller.shared.response.EvidenceImageResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class DisputeResponse extends ResponseDto {
    public List<EvidenceImageResponse> attachments;
    public String createdAt;
    public String id;
    public List<DisputeMessageResponse> messages;
    public String orderCode;
    public String orderId;
    public DisputeResolutionResponse resolution;
    public String shopId;
    public String status;
    public String type;
    public String updatedAt;
    public String userId;
    public String _id;
    public String returnId;
    public OrderResponse orderSnapshot;
    public ReturnResponse returnSnapshot;
}
