package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class OrderRecipientResponse extends ResponseDto {
    public String addressLine;
    public String addressVersion;
    public OrderRecipientCarrierAddressResponse carrierAddress;
    public String carrierLegacyWardCode;
    public String datasetVersion;
    public String districtCode;
    public String districtName;
    public String fullAddress;
    public String name;
    public String note;
    public String phone;
    public String provinceCode;
    public String provinceName;
    public String wardCode;
    public String wardName;
}
