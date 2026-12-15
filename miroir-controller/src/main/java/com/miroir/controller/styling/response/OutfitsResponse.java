package com.miroir.controller.styling.response;

import com.miroir.controller.reporting.response.PaginationResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class OutfitsResponse extends ResponseDto {

    public List<OutfitResponse> outfits;

    public PaginationResponse pagination;
}
