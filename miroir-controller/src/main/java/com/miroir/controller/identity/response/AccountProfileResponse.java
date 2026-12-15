package com.miroir.controller.identity.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class AccountProfileResponse extends ResponseDto {
    public String fitConsentAt;
    public String gender;
    public AccountProfileMeasurementResponse measurements;
    public String modelImageUrl;
    public List<String> stylePreferences;
    public String modelImagePublicId;
    public String fitPreference;
    public String bodyShape;
    public String skinTone;
    public Number age;
    public Boolean fitConsent;
}
