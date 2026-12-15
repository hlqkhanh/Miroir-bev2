package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ReturnShipmentResponse extends ResponseDto {
    public List<ReturnShipmentAttachmentResponse> attachments;
    public String submittedAt;
    public String trackingCode;
}
