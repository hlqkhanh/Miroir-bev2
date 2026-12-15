package com.miroir.controller.returns.response;

import com.miroir.controller.shared.response.EvidenceImageResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class DisputeMessageResponse extends ResponseDto {
    public String actorId;
    public String actorType;
    public List<EvidenceImageResponse> attachments;
    public String createdAt;
    public String id;
    public String message;
}
