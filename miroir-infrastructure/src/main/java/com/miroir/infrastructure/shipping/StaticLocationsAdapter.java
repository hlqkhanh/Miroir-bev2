package com.miroir.infrastructure.shipping;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.shipping.LocationsPort;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.*;

public final class StaticLocationsAdapter implements LocationsPort {
    public com.miroir.application.shipping.model.RecipientSnapshot migrateRecipient(
            com.miroir.application.shipping.model.RecipientSnapshot address) {
        return RecipientDocuments.read(migrate(RecipientDocuments.address(address)));
    }

    private final Map<String, Object> current, legacy, conversion;
    private final Map<String, Map<String, Object>> oldWards = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> areas = new HashMap<>();

    public StaticLocationsAdapter(JsonPort json) {
        current = load(json, "vn-admin-units-v2.json");
        legacy = load(json, "vn-admin-units.json");
        conversion = load(json, "vn-ward-conversion.json");
        for (var p : docs(legacy.get("provinces")))
            for (var d : docs(p.get("districts")))
                for (var ward : docs(d.get("wards")))
                    oldWards.put(
                            code(ward.get("code")),
                            m(
                                    "provinceCode",
                                    p.get("code"),
                                    "provinceName",
                                    p.get("name"),
                                    "districtCode",
                                    d.get("code"),
                                    "districtName",
                                    d.get("name"),
                                    "wardCode",
                                    ward.get("code"),
                                    "wardName",
                                    ward.get("name")));
        for (var entry : obj(conversion.get("wards")).entrySet()) {
            var old = oldWards.get(entry.getKey());
            if (old == null) continue;
            for (var target : docs(obj(entry.getValue()).get("targets"))) {
                String key = code(target.get("provinceCode")) + ":" + code(target.get("wardCode"));
                var row = copy(old);
                row.put(
                        "label",
                        old.get("wardName")
                                + ", "
                                + old.get("districtName")
                                + ", "
                                + old.get("provinceName"));
                areas.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }
        }
    }

    private Map<String, Object> load(JsonPort json, String name) {
        try (InputStream in = getClass().getResourceAsStream("/data/" + name)) {
            if (in == null) throw new IllegalStateException("Missing location dataset " + name);
            return json.decode(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String code(Object x) {
        return str(x).replaceFirst("^0+(?=\\d)", "");
    }

    private Map<String, Object> province(String code, boolean v2) {
        return docs((v2 ? current : legacy).get("provinces")).stream()
                .filter(x -> code(x.get("code")).equals(code(code)))
                .findFirst()
                .orElseThrow(
                        () ->
                                new ApiFailure(
                                        400, "Tỉnh/thành không có trong danh mục sau sáp nhập."));
    }

    public String version() {
        return text(current, "datasetVersion");
    }

    public List<Map<String, Object>> provinces(boolean v2) {
        return docs((v2 ? current : legacy).get("provinces")).stream()
                .map(x -> pick(x, "code", "name"))
                .toList();
    }

    public List<Map<String, Object>> districts(String p) {
        return docs(province(p, false).get("districts")).stream()
                .map(x -> pick(x, "code", "name"))
                .toList();
    }

    public List<Map<String, Object>> wards(String p, boolean v2) {
        if (v2) return docs(province(p, true).get("wards"));
        for (var province : docs(legacy.get("provinces")))
            for (var district : docs(province.get("districts")))
                if (code(district.get("code")).equals(code(p)))
                    return docs(district.get("wards")).stream()
                            .map(x -> pick(x, "code", "name"))
                            .toList();
        throw new ApiFailure(400, "District was not found.");
    }

    public List<Map<String, Object>> deliveryAreas(String p, String w) {
        var out = new ArrayList<>(areas.getOrDefault(code(p) + ":" + code(w), List.of()));
        Collator col = Collator.getInstance(Locale.forLanguageTag("vi"));
        out.sort((a, b) -> col.compare(a.get("label"), b.get("label")));
        return out;
    }

    public Map<String, Object> resolve(Map<String, Object> address) {
        return LocationDocuments.resolved(
                resolve(
                        new com.miroir.application.shipping.model.LocationSelection(
                                text(address, "addressVersion"),
                                text(address, "provinceCode"),
                                text(address, "districtCode"),
                                text(address, "wardCode"),
                                text(address, "carrierLegacyWardCode"))));
    }

    public Map<String, Object> presentation(
            com.miroir.application.shipping.model.ResolvedLocation location) {
        return LocationDocuments.resolved(location);
    }

    public com.miroir.application.shipping.model.ResolvedLocation resolve(
            com.miroir.application.shipping.model.LocationSelection selection) {
        if (!"v2".equals(selection.addressVersion())) {
            var old = oldWards.get(code(selection.wardCode()));
            require(
                    old != null
                            && code(old.get("provinceCode")).equals(code(selection.provinceCode()))
                            && code(old.get("districtCode")).equals(code(selection.districtCode())),
                    400,
                    "Invalid province, district or ward.");
            return new com.miroir.application.shipping.model.ResolvedLocation(
                    false, text(legacy, "datasetVersion"), LocationDocuments.area(old), null);
        }
        var province = province(selection.provinceCode(), true);
        var ward =
                docs(province.get("wards")).stream()
                        .filter(w -> code(w.get("code")).equals(code(selection.wardCode())))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new ApiFailure(
                                                400,
                                                "Tỉnh/thành và phường/xã sau sáp nhập không hợp"
                                                    + " lệ."));
        var choices = deliveryAreas(text(province, "code"), text(ward, "code"));
        String selectedCode = selection.carrierLegacyWardCode();
        var selected =
                selectedCode.isBlank()
                        ? (choices.size() == 1 ? choices.getFirst() : null)
                        : choices.stream()
                                .filter(a -> code(a.get("wardCode")).equals(code(selectedCode)))
                                .findFirst()
                                .orElse(null);
        require(
                selectedCode.isBlank() || selected != null,
                400,
                "Khu vực giao hàng cũ không thuộc phường/xã đã chọn.");
        return new com.miroir.application.shipping.model.ResolvedLocation(
                true,
                version(),
                new com.miroir.application.shipping.model.ResolvedLocation.Area(
                        text(province, "code"),
                        text(province, "name"),
                        "",
                        "",
                        text(ward, "code"),
                        text(ward, "name"),
                        null),
                selected == null ? null : LocationDocuments.area(selected));
    }

    public Map<String, Object> migrate(Map<String, Object> address) {
        if ("v2".equals(address.get("addressVersion"))) return address;
        var row = obj(obj(conversion.get("wards")).get(code(address.get("wardCode"))));
        var out = copy(address);
        try {
            var old = resolve(address);
            require(
                    !row.isEmpty()
                            && !yes(row.get("partlyMerged"))
                            && docs(row.get("targets")).size() == 1
                            && code(row.get("provinceCode"))
                                    .equals(code(address.get("provinceCode")))
                            && code(row.get("districtCode"))
                                    .equals(code(address.get("districtCode"))),
                    400,
                    "");
            var target = copy(docs(row.get("targets")).getFirst());
            target.put("addressVersion", "v2");
            target.put("carrierLegacyWardCode", address.get("wardCode"));
            var next = resolve(target);
            out.putAll(next);
            out.put("requiresAddressConfirmation", false);
            old.put("fullAddress", address.get("fullAddress"));
            out.put("legacyAddress", address.getOrDefault("legacyAddress", old));
            out.put(
                    "fullAddress",
                    address.get("addressLine")
                            + ", "
                            + next.get("wardName")
                            + ", "
                            + next.get("provinceName"));
        } catch (ApiFailure e) {
            out.put("requiresAddressConfirmation", true);
        }
        return out;
    }
}
