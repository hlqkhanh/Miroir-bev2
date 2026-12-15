package com.miroir.controller.shipping.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class AddressResponse extends ResponseDto {
    public String _id;
    public String addressLine;
    public String addressVersion;
    public AddressCarrierAddressResponse carrierAddress;
    public String carrierLegacyWardCode;
    public String createdAt;
    public String datasetVersion;
    public String districtCode;
    public String districtName;
    public String fullAddress;
    public String id;
    public Boolean isDefault;
    public String label;
    public String phone;
    public String provinceCode;
    public String provinceName;
    public String recipientName;
    public String updatedAt;
    public String userId;
    public String wardCode;
    public String wardName;
}
