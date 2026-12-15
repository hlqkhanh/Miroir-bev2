package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopAdviceDataDataQualityResponse extends ResponseDto {
    public Number mockOrderCount;
    public Number realOrderCount;
    public Boolean containsMockData;
    public List<String> scenarios;
}
