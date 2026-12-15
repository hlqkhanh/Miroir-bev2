package com.miroir.application.shipping.model;

import static com.miroir.domain.shared.Values.str;

import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.application.shipping.command.PickupAddressInput;

public record LocationSelection(
        String addressVersion,
        String provinceCode,
        String districtCode,
        String wardCode,
        String carrierLegacyWardCode) {
    public static LocationSelection from(AddressEditCommand input) {
        return new LocationSelection(
                str(input.addressVersion()),
                str(input.provinceCode()),
                str(input.districtCode()),
                str(input.wardCode()),
                str(input.carrierLegacyWardCode()));
    }

    public static LocationSelection from(PickupAddressInput input) {
        return new LocationSelection(
                str(input.addressVersion()),
                str(input.provinceCode()),
                str(input.districtCode()),
                str(input.wardCode()),
                str(input.carrierLegacyWardCode()));
    }
}
