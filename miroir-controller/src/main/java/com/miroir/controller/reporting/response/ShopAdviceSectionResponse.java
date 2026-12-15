package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ShopAdviceSectionResponse extends ResponseDto {
    public String id;
    public String category;
    public String priority;
    public String status;
    public String title;
    public List<ShopAdviceSectionEvidenceResponse> evidence;
    public String reasoning;
    public List<String> actions;
    public String limitation;
    public String followUp;
}
