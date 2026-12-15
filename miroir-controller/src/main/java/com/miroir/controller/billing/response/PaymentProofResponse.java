package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PaymentProofResponse extends ResponseDto {
    public String imageUrl;
    public String publicId;
    public String uploadedBy;
    public String uploadedAt;
}
