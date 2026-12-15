package com.miroir.application.shipping.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record PickupAddressInput(
        String addressVersion,
        String provinceCode,
        String districtCode,
        String wardCode,
        String province_code,
        String district_code,
        String ward_code,
        String province_name,
        String district_name,
        String ward_name,
        String address_detail,
        String phone,
        String contact_name,
        String carrierLegacyWardCode) {
    public static PickupAddressInput empty() {
        return new PickupAddressInput(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
