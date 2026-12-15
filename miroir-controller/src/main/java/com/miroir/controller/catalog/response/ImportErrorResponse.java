package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ImportErrorResponse extends ResponseDto {
    public Number row;
    public String field;
    public String message;
}
