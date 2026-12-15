package com.miroir.application.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.shipping.model.ShippingRate;

import java.util.*;

public final class DefaultShippingSupport implements ShippingPort {
    private final ReadStore store;
    private final ShippingConfigSupport configs;
    private final CarrierPort carrier;

    public DefaultShippingSupport(ReadStore store) {
        this(store, null, null);
    }

    public DefaultShippingSupport(
            ReadStore store, ShippingConfigSupport configs, CarrierPort carrier) {
        this.store = store;
        this.configs = configs;
        this.carrier = carrier;
    }

    public static ShippingRate defaultRate(long value) {
        long fee =
                DomainFailures.translate(
                                () -> com.miroir.domain.shipping.ShippingPrice.shopDefault(value))
                        .amount();
        return new ShippingRate(
                "DEFAULT",
                "SHOP_DEFAULT",
                "Giao hàng mặc định",
                fee,
                "Shop sẽ liên hệ để giao hàng",
                fee == 0
                        ? "Miễn phí giao hàng cho đơn trên 500.000đ sau giảm giá."
                        : "Phí 10.000đ. Miễn phí với đơn trên 500.000đ sau giảm giá.");
    }

    public List<ShippingRate> rates(
            String shopId,
            long value,
            com.miroir.application.shipping.command.AddressEditCommand recipient,
            long weight) {
        var configs =
                store.find(
                        "shop_shipping_configs",
                        m(
                                "shopId",
                                shopId,
                                "is_active",
                                true,
                                "provider",
                                m("$in", List.of("GHN", "GHTK"))),
                        m(),
                        0,
                        0);
        if (configs.isEmpty()) return List.of(defaultRate(value));
        if (carrier == null)
            throw new IllegalStateException(
                    "Carrier adapter is required when carriers are enabled");
        String province =
                str(recipient.provinceName()).isBlank()
                        ? str(recipient.province())
                        : str(recipient.provinceName());
        String district =
                str(recipient.districtName()).isBlank()
                        ? str(recipient.district())
                        : str(recipient.districtName());
        String ward =
                str(recipient.wardName()).isBlank()
                        ? str(recipient.ward())
                        : str(recipient.wardName());
        String line =
                str(recipient.addressLine()).isBlank()
                        ? str(recipient.address_detail())
                        : str(recipient.addressLine());
        if ("v2".equals(str(recipient.addressVersion()))) {
            var location =
                    this.configs.resolveLocation(
                            com.miroir.application.shipping.model.LocationSelection.from(
                                    recipient));
            com.miroir.application.shared.ApiFailure.require(
                    location.carrierArea() != null,
                    400,
                    "Vui lòng xác nhận khu vực giao hàng để hãng vận chuyển tính đúng phí.");
            province = location.carrierArea().provinceName();
            district = location.carrierArea().districtName();
            ward = location.carrierArea().wardName();
        } else
            com.miroir.application.shared.ApiFailure.require(
                    !province.isBlank() && !district.isBlank() && !ward.isBlank(),
                    400,
                    "Vui lòng xác nhận đầy đủ khu vực giao hàng.");
        var delivery =
                new com.miroir.application.shipping.model.CarrierRateQuery(
                        province, district, ward, line, weight, value);
        List<ShippingRate> results = new ArrayList<>();
        for (var config : configs)
            try {
                var result = carrier.fee(delivery, this.configs.providerConfig(config));
                if (result.validFee()) results.add(result);
            } catch (RuntimeException e) {
                System.getLogger(getClass().getName())
                        .log(System.Logger.Level.WARNING, "Carrier rate failed: " + e.getMessage());
            }
        if (results.isEmpty())
            throw new ApiFailure(
                    409,
                    "Không thể tính phí vận chuyển. Shop cần kiểm tra địa chỉ lấy hàng, danh mục"
                            + " địa bàn hoặc cấu hình hãng vận chuyển.");
        return results;
    }

    public com.miroir.application.shipping.model.ShippingQuote checkout(
            String shopId,
            long value,
            com.miroir.application.shipping.model.RecipientSnapshot recipient,
            com.miroir.application.commerce.command.CheckoutCommand.ShippingSelection selected) {
        var rates = rates(shopId, value, recipient.addressCommand(), 1000);
        var rate =
                "DEFAULT".equals(rates.getFirst().provider())
                        ? rates.getFirst()
                        : rates.stream()
                                .filter(
                                        candidate ->
                                                Objects.equals(
                                                                candidate.provider(),
                                                                selected == null
                                                                        ? null
                                                                        : selected.provider())
                                                        && Objects.equals(
                                                                candidate.serviceId(),
                                                                selected == null
                                                                        ? null
                                                                        : selected.serviceId())
                                                        && candidate.fee().longValue()
                                                                == (selected == null
                                                                        ? 0
                                                                        : selected.fee()))
                                .findFirst()
                                .orElseThrow(
                                        () ->
                                                new ApiFailure(
                                                        409,
                                                        "Phí giao hàng đã thay đổi. Vui lòng tải"
                                                                + " lại trang để cập nhật."));
        return rate.checkoutQuote();
    }
}
