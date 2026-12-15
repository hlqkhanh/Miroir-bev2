package com.miroir.controller.reporting.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopAdviceResponse extends ResponseDto {
    public String _id;
    public String key;
    public String createdAt;
    public ShopAdviceDataResponse data;
    public ShopAdviceDataQualityResponse dataQuality;
    public String headline;
    public String id;
    public String ownerId;
    public ShopAdvicePeriodResponse period;
    public String range;
    public List<ShopAdviceSectionResponse> sections;
    public ShopResponse shop;
    public String source;
    public String summary;
    public String text;
    public Number version;
}
