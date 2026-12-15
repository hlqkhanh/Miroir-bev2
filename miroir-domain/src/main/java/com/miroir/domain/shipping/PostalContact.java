package com.miroir.domain.shipping;

import static com.miroir.domain.shared.DomainViolation.*;

public record PostalContact(
        String recipientName,
        String phone,
        String addressLine,
        String provinceCode,
        String districtCode,
        String wardCode,
        String addressVersion) {
    public void validate() {
        boolean v2 = "v2".equals(addressVersion);
        require(
                !recipientName.isBlank()
                        && !phone.isBlank()
                        && !addressLine.isBlank()
                        && !provinceCode.isBlank()
                        && !wardCode.isBlank()
                        && (v2 || !districtCode.isBlank()),
                Kind.INVALID_INPUT,
                v2
                        ? "Vui lòng nhập người nhận, số điện thoại, tỉnh/thành, phường/xã và địa chỉ chi tiết."
                        : "recipientName, phone, provinceCode, districtCode, wardCode and addressLine are required.");
    }
}
