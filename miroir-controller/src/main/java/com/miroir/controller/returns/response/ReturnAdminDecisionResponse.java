package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ReturnAdminDecisionResponse extends ResponseDto {
    public Boolean approved;
    public String reason;
    public String adminId;
    public String decidedAt;
}
