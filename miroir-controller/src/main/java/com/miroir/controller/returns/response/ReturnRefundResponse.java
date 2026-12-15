package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ReturnRefundResponse extends ResponseDto {
    public Number amount;
    public String note;
    public ReturnRefundProofResponse proof;
    public String refundedAt;
    public String refundedBy;
}
