package com.miroir.infrastructure.shipping;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.shipping.CarrierPort;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class CarrierHttpAdapter implements CarrierPort {
    private final HttpPort http;
    private final String environment;
    private final Map<String, List<Map<String, Object>>> cache = new ConcurrentHashMap<>();

    public CarrierHttpAdapter(HttpPort h, String e) {
        http = h;
        environment = e;
    }

    private String base(Map<String, Object> c) {
        boolean production = "PRODUCTION".equals(c.getOrDefault("environment", environment));
        return "GHN".equals(c.get("provider"))
                ? production ? "https://online-gateway.ghn.vn" : "https://dev-online-gateway.ghn.vn"
                : production
                        ? "https://services.giaohangtietkiem.vn"
                        : "https://services-staging.ghtklab.com";
    }

    private String query(Map<String, Object> q) {
        return q.entrySet().stream()
                .filter(e -> e.getValue() != null)
                .map(
                        e ->
                                URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                                        + "="
                                        + URLEncoder.encode(
                                                str(e.getValue()), StandardCharsets.UTF_8))
                .collect(java.util.stream.Collectors.joining("&"));
    }

    private Map<String, Object> request(
            String method, String endpoint, Map<String, Object> b, Map<String, Object> c) {
        String token = str(at(c, "credentials.api_token"));
        require(!token.isBlank(), 502, "Shipping API token is missing in shop config");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Token", token);
        if ("GHN".equals(c.get("provider")) && !str(at(c, "credentials.client_id")).isBlank())
            headers.put("ShopId", String.valueOf(number(at(c, "credentials.client_id"))));
        var response =
                http.request(
                        method,
                        base(c)
                                + endpoint
                                + ("GET".equals(method) && b != null ? "?" + query(b) : ""),
                        headers,
                        "GET".equals(method) ? null : b,
                        5);
        if ("GHN".equals(c.get("provider")))
            require(
                    response.get("code") == null || number(response.get("code")) == 200,
                    502,
                    text(response, "message"));
        else
            require(
                    yes(response.get("success")),
                    502,
                    text(response, "message").isBlank()
                            ? "GHTK request failed."
                            : text(response, "message"));
        return response;
    }

    private String clean(String s) {
        String n =
                s.replaceAll(
                                "(?iu)tỉnh|thành phố|tp\\.|tp|quận|huyện|thị xã|phường|xã|thị trấn",
                                "")
                        .trim()
                        .toLowerCase(Locale.ROOT);
        String[][] pairs = {
            {"òa", "oà"},
            {"óa", "oá"},
            {"ỏa", "oả"},
            {"õa", "oã"},
            {"ọa", "oạ"},
            {"òe", "oè"},
            {"óe", "oé"},
            {"ỏe", "oẻ"},
            {"õe", "oẽ"},
            {"ọe", "oẹ"},
            {"ùy", "uỳ"},
            {"úy", "uý"},
            {"ủy", "uỷ"},
            {"ũy", "uỹ"},
            {"ụy", "uỵ"}
        };
        for (var p : pairs) n = n.replace(p[0], p[1]);
        return n;
    }

    private Map<String, Object> unique(List<Map<String, Object>> list, String name, String field) {
        var exact = list.stream().filter(x -> clean(text(x, field)).equals(clean(name))).toList();
        var matches =
                exact.isEmpty()
                        ? list.stream()
                                .filter(
                                        x ->
                                                arr(x.get("NameExtension")).stream()
                                                        .anyMatch(
                                                                a ->
                                                                        clean(str(a))
                                                                                .equals(
                                                                                        clean(
                                                                                                name))))
                                .toList()
                        : exact;
        require(matches.size() == 1, 502, "Carrier locality is missing or ambiguous: " + name);
        return matches.getFirst();
    }

    private List<Map<String, Object>> geography(String type, Object parent, Map<String, Object> c) {
        String key = base(c) + ":" + type + ":" + parent;
        return cache.computeIfAbsent(
                key,
                k -> {
                    var response =
                            request(
                                    "GET",
                                    "/shiip/public-api/master-data/" + type,
                                    "province".equals(type)
                                            ? null
                                            : m(
                                                    "district".equals(type)
                                                            ? "province_id"
                                                            : "district_id",
                                                    parent),
                                    c);
                    require(
                            response.get("data") instanceof List<?>,
                            502,
                            "GHN API returned empty " + type + " data");
                    return docs(response.get("data"));
                });
    }

    private Map<String, Object> locality(
            String province, String district, String ward, Map<String, Object> c) {
        require(
                !province.isBlank() && !district.isBlank() && !ward.isBlank(),
                502,
                "Missing verified carrier locality.");
        var p = unique(geography("province", null, c), province, "ProvinceName");
        var d = unique(geography("district", p.get("ProvinceID"), c), district, "DistrictName");
        var w = unique(geography("ward", d.get("DistrictID"), c), ward, "WardName");
        return m("districtId", d.get("DistrictID"), "wardCode", w.get("WardCode"));
    }

    public com.miroir.application.shipping.model.ShippingRate fee(
            com.miroir.application.shipping.model.CarrierRateQuery query,
            Map<String, Object> config) {
        var pickup = obj(config.get("pickup_address"));
        if ("GHN".equals(config.get("provider"))) {
            var to = locality(query.provinceName(), query.districtName(), query.wardName(), config);
            var from =
                    locality(
                            text(pickup, "province_name"),
                            text(pickup, "district_name"),
                            text(pickup, "ward_name"),
                            config);
            var payload =
                    m(
                            "from_district_id",
                            from.get("districtId"),
                            "from_ward_code",
                            from.get("wardCode"),
                            "service_type_id",
                            2,
                            "to_district_id",
                            to.get("districtId"),
                            "to_ward_code",
                            to.get("wardCode"),
                            "weight",
                            query.itemsWeight(),
                            "insurance_value",
                            query.itemsValue());
            if (!str(at(config, "credentials.client_id")).isBlank())
                payload.put("shop_id", number(at(config, "credentials.client_id")));
            var response =
                    request("POST", "/shiip/public-api/v2/shipping-order/fee", payload, config);
            return rate(
                    "GHN",
                    "GHN_STD",
                    "Giao Hàng Nhanh",
                    at(response, "data.total"),
                    "Dự kiến 2-3 ngày");
        }
        require("GHTK".equals(config.get("provider")), 400, "Unsupported shipping provider.");
        var response =
                request(
                        "GET",
                        "/services/shipment/fee",
                        m(
                                "pick_province",
                                pickup.get("province_name"),
                                "pick_district",
                                pickup.get("district_name"),
                                "province",
                                query.provinceName(),
                                "district",
                                query.districtName(),
                                "pick_ward",
                                pickup.get("ward_name"),
                                "ward",
                                query.wardName(),
                                "address",
                                query.addressLine(),
                                "weight",
                                query.itemsWeight(),
                                "value",
                                query.itemsValue(),
                                "deliver_option",
                                "none"),
                        config);
        return rate(
                "GHTK",
                "GHTK_STD",
                "Giao Hàng Tiết Kiệm",
                at(response, "fee.fee"),
                "Dự kiến 2-4 ngày");
    }

    private com.miroir.application.shipping.model.ShippingRate rate(
            String provider, String serviceId, String name, Object amount, String delivery) {
        return new com.miroir.application.shipping.model.ShippingRate(
                provider, serviceId, name, amount instanceof Number n ? n : null, delivery, null);
    }

    public Map<String, Object> create(Map<String, Object> r, Map<String, Object> c) {
        var to = obj(r.get("recipient"));
        var from = obj(c.get("pickup_address"));
        boolean cash = "cash".equals(r.get("paymentMethod"));
        if ("GHN".equals(c.get("provider"))) {
            var loc =
                    locality(
                            text(to, "provinceName"),
                            text(to, "districtName"),
                            text(to, "wardName"),
                            c);
            var payload =
                    m(
                            "payment_type_id",
                            1,
                            "note",
                            to.get("note"),
                            "required_note",
                            "CHOXEMHANGKHONGTHU",
                            "client_order_code",
                            r.get("orderCode"),
                            "to_name",
                            to.get("name"),
                            "to_phone",
                            to.get("phone"),
                            "to_address",
                            to.get("addressLine"),
                            "to_province_name",
                            to.get("provinceName"),
                            "to_district_name",
                            to.get("districtName"),
                            "to_ward_name",
                            to.get("wardName"),
                            "from_address",
                            from.get("address_detail"),
                            "from_province_name",
                            from.get("province_name"),
                            "from_district_name",
                            from.get("district_name"),
                            "from_ward_name",
                            from.get("ward_name"),
                            "from_phone",
                            from.get("phone"),
                            "from_name",
                            from.get("contact_name"),
                            "cod_amount",
                            cash ? r.get("total") : 0,
                            "to_ward_code",
                            loc.get("wardCode"),
                            "to_district_id",
                            loc.get("districtId"),
                            "weight",
                            500,
                            "service_type_id",
                            2,
                            "items",
                            docs(r.get("items")).stream()
                                    .map(
                                            i ->
                                                    m(
                                                            "name",
                                                            i.get("name"),
                                                            "quantity",
                                                            i.get("quantity"),
                                                            "weight",
                                                            500))
                                    .toList());
            var response =
                    request("POST", "/shiip/public-api/v2/shipping-order/create", payload, c);
            return m(
                    "provider",
                    "GHN",
                    "tracking_code",
                    at(response, "data.order_code"),
                    "provider_order_id",
                    at(response, "data.order_code"));
        }
        require("GHTK".equals(c.get("provider")), 400, "Unsupported shipping provider.");
        var order =
                m(
                        "id",
                        r.get("orderCode"),
                        "pick_name",
                        c.getOrDefault("shop_name", "Shop"),
                        "pick_address",
                        from.get("address_detail"),
                        "pick_province",
                        from.get("province_name"),
                        "pick_district",
                        from.get("district_name"),
                        "pick_tel",
                        from.get("phone"),
                        "pick_ward",
                        from.get("ward_name"),
                        "tel",
                        to.get("phone"),
                        "name",
                        to.get("name"),
                        "address",
                        to.get("addressLine"),
                        "province",
                        to.get("provinceName"),
                        "district",
                        to.get("districtName"),
                        "ward",
                        to.get("wardName"),
                        "hamlet",
                        "Khác",
                        "is_freeship",
                        1,
                        "pick_money",
                        cash ? r.get("total") : 0,
                        "note",
                        to.get("note"));
        var response =
                request(
                        "POST",
                        "/services/shipment/order",
                        m(
                                "products",
                                docs(r.get("items")).stream()
                                        .map(
                                                i ->
                                                        m(
                                                                "name",
                                                                i.get("name"),
                                                                "weight",
                                                                0.5,
                                                                "quantity",
                                                                i.get("quantity")))
                                        .toList(),
                                "order",
                                order),
                        c);
        return m(
                "provider",
                "GHTK",
                "tracking_code",
                at(response, "order.label"),
                "provider_order_id",
                at(response, "order.partner_id"));
    }
}
