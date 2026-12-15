package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public abstract class ImportJobBaseResponse extends ResponseDto {
    public String _id;
    public String id;
    public String ownerId;
    public String shopId;
    public String fileName;
    public String status;
    public Number totalRows;
    public Number successCount;
    public Number failedCount;
    public List<ImportErrorResponse> errors;
    public String createdAt;
    public String updatedAt;
    public String completedAt;
    public Number aiReadyCount;
    public Number aiUpdateRequiredCount;
}
