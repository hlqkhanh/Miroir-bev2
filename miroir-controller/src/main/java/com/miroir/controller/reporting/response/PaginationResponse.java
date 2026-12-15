package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class PaginationResponse extends ResponseDto {
    public Number limit;
    public String order;
    public Number page;
    public Number total;
    public Number totalPages;
}
