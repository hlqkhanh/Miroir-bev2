package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.EvidenceImageResponse;
import com.miroir.controller.shared.response.ResponseDto;

public final class OrderRefundResponse extends ResponseDto {
    public Number amount;
    public String status;
    public String note;
    public EvidenceImageResponse proof;
    public String handledBy;
    public String refundedAt;
    public String requestedAt;
}
