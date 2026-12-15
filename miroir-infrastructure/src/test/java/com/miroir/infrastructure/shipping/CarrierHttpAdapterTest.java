package com.miroir.infrastructure.shipping;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.atomic.*;

class CarrierHttpAdapterTest {
    private com.miroir.application.shipping.model.CarrierRateQuery rate(
            Map<String, Object> request) {
        var to = obj(request.get("deliveryAddress"));
        return new com.miroir.application.shipping.model.CarrierRateQuery(
                text(to, "provinceName"),
                text(to, "districtName"),
                text(to, "wardName"),
                text(to, "addressLine"),
                number(request.getOrDefault("itemsWeight", 500)),
                number(request.getOrDefault("itemsValue", 0)));
    }

    @Test
    void ambiguousAliasesStillFailInsteadOfChoosingAnArbitraryProvince() {
        HttpPort http =
                (method, url, headers, payload, timeout) ->
                        m(
                                "code",
                                200,
                                "data",
                                List.of(
                                        m(
                                                "ProvinceID",
                                                1,
                                                "ProvinceName",
                                                "Region A",
                                                "NameExtension",
                                                List.of("Test locality")),
                                        m(
                                                "ProvinceID",
                                                2,
                                                "ProvinceName",
                                                "Region B",
                                                "NameExtension",
                                                List.of("Test locality"))));
        var adapter = new CarrierHttpAdapter(http, "SANDBOX");
        var config =
                m("provider", "GHN", "credentials", m("api_token", "fake"), "pickup_address", m());
        var request =
                m(
                        "deliveryAddress",
                        m(
                                "provinceName",
                                "Test locality",
                                "districtName",
                                "District",
                                "wardName",
                                "Ward"));
        var error = assertThrows(ApiFailure.class, () -> adapter.fee(rate(request), config));
        assertEquals(502, error.status());
        assertTrue(error.getMessage().contains("ambiguous"));
    }

    @Test
    void resolvesGhnGeographyCachesItAndPreservesWeightAndDeclaredValue() {
        AtomicInteger geo = new AtomicInteger();
        AtomicReference<Map<String, Object>> fee = new AtomicReference<>();
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    assertTrue(url.startsWith("https://dev-online-gateway.ghn.vn/"));
                    assertEquals("fake", headers.get("Token"));
                    assertEquals(5, timeout);
                    if (url.contains("master-data/province")) {
                        geo.incrementAndGet();
                        return m(
                                "code",
                                200,
                                "data",
                                List.of(
                                        m(
                                                "ProvinceID",
                                                2002,
                                                "ProvinceName",
                                                "Hà Nội 02",
                                                "NameExtension",
                                                List.of("Hà Nội")),
                                        m("ProvinceID", 1, "ProvinceName", "Hà Nội")));
                    }
                    if (url.contains("master-data/district")) {
                        assertTrue(
                                url.endsWith("province_id=1"),
                                "Exact Hà Nội must win over the Hà Nội 02 alias");
                        geo.incrementAndGet();
                        return m(
                                "code",
                                200,
                                "data",
                                List.of(m("DistrictID", 2, "DistrictName", "Ba Đình")));
                    }
                    if (url.contains("master-data/ward")) {
                        geo.incrementAndGet();
                        return m(
                                "code",
                                200,
                                "data",
                                List.of(m("WardCode", "3", "WardName", "Phúc Xá")));
                    }
                    fee.set(obj(payload));
                    return m("code", 200, "data", m("total", 30000));
                };
        var adapter = new CarrierHttpAdapter(http, "SANDBOX");
        var config =
                m(
                        "provider",
                        "GHN",
                        "credentials",
                        m("api_token", "fake", "client_id", "123"),
                        "pickup_address",
                        m(
                                "province_name",
                                "Hà Nội",
                                "district_name",
                                "Ba Đình",
                                "ward_name",
                                "Phúc Xá"));
        var request =
                m(
                        "itemsWeight",
                        2300,
                        "itemsValue",
                        200000,
                        "deliveryAddress",
                        m(
                                "provinceName",
                                "Hà Nội",
                                "districtName",
                                "Ba Đình",
                                "wardName",
                                "Phúc Xá"));
        assertEquals(30000, number(adapter.fee(rate(request), config).fee()));
        adapter.fee(rate(request), config);
        assertEquals(3, geo.get());
        assertEquals(2300L, fee.get().get("weight"));
        assertEquals(200000L, fee.get().get("insurance_value"));
        assertEquals(2, fee.get().get("to_district_id"));
        assertEquals("3", fee.get().get("to_ward_code"));
    }

    @Test
    void sendsGhtkWeightInQueryAndRejectsProviderErrors() {
        AtomicReference<String> target = new AtomicReference<>();
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    target.set(url);
                    return m("success", true, "fee", m("fee", 25000));
                };
        var adapter = new CarrierHttpAdapter(http, "SANDBOX");
        var config =
                m(
                        "provider",
                        "GHTK",
                        "credentials",
                        m("api_token", "fake"),
                        "pickup_address",
                        m("province_name", "Hà Nội", "district_name", "Ba Đình"));
        var request =
                m(
                        "itemsWeight",
                        2300,
                        "itemsValue",
                        200000,
                        "deliveryAddress",
                        m(
                                "provinceName",
                                "Hà Nội",
                                "districtName",
                                "Ba Đình",
                                "wardName",
                                "Phúc Xá"));
        assertEquals(25000, number(adapter.fee(rate(request), config).fee()));
        assertTrue(target.get().contains("weight=2300"));
        var failing =
                new CarrierHttpAdapter(
                        (method, url, headers, payload, timeout) ->
                                m("success", false, "message", "Invalid address"),
                        "SANDBOX");
        assertEquals(
                502,
                assertThrows(ApiFailure.class, () -> failing.fee(rate(request), config)).status());
    }
}
