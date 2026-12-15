package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class AiJobResponse extends ResponseDto {
    public String _id;
    public String id;
    public String ownerId;
    public String shopId;
    public String status;
    public Number totalCount;
    public Number processedCount;
    public Number failedCount;
    public List<AiJobErrorResponse> errors;
    public String createdAt;
    public String updatedAt;
    public String completedAt;
}
