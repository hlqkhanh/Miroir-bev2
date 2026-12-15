package com.miroir.application.shipping.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record AddressEditCommand(
        String recipientName,
        String name,
        String phone,
        String label,
        String addressLine,
        String provinceCode,
        String provinceName,
        String districtCode,
        String districtName,
        String wardCode,
        String wardName,
        String addressVersion,
        String carrierLegacyWardCode,
        String note,
        Boolean isDefault,
        Boolean setAsDefault,
        String province,
        String district,
        String ward,
        String address_detail) {
    public static AddressEditCommand empty() {
        return new AddressEditCommand(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    public AddressEditCommand overlay(AddressEditCommand patch) {
        return new AddressEditCommand(
                patch.recipientName() != null ? patch.recipientName() : recipientName,
                patch.name() != null ? patch.name() : name,
                patch.phone() != null ? patch.phone() : phone,
                patch.label() != null ? patch.label() : label,
                patch.addressLine() != null ? patch.addressLine() : addressLine,
                patch.provinceCode() != null ? patch.provinceCode() : provinceCode,
                patch.provinceName() != null ? patch.provinceName() : provinceName,
                patch.districtCode() != null ? patch.districtCode() : districtCode,
                patch.districtName() != null ? patch.districtName() : districtName,
                patch.wardCode() != null ? patch.wardCode() : wardCode,
                patch.wardName() != null ? patch.wardName() : wardName,
                patch.addressVersion() != null ? patch.addressVersion() : addressVersion,
                patch.carrierLegacyWardCode() != null
                        ? patch.carrierLegacyWardCode()
                        : carrierLegacyWardCode,
                patch.note() != null ? patch.note() : note,
                patch.isDefault() != null ? patch.isDefault() : isDefault,
                patch.setAsDefault() != null ? patch.setAsDefault() : setAsDefault,
                patch.province() != null ? patch.province() : province,
                patch.district() != null ? patch.district() : district,
                patch.ward() != null ? patch.ward() : ward,
                patch.address_detail() != null ? patch.address_detail() : address_detail);
    }
}
