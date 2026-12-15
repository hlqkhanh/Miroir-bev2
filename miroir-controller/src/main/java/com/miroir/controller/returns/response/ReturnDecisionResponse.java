package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ReturnDecisionResponse extends ResponseDto {
    public Boolean approved;
    public String decidedAt;
    public String decidedBy;
    public String reason;
}
