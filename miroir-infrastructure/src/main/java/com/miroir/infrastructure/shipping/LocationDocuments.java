package com.miroir.infrastructure.shipping;

import com.miroir.application.shipping.model.ResolvedLocation;
import java.util.*;
import static com.miroir.domain.shared.Values.*;

/** Dataset/provider/document mapping; no validation lives here. */
public final class LocationDocuments {
    private LocationDocuments() {}

    public static ResolvedLocation.Area area(Map<String, Object> row) {
        return new ResolvedLocation.Area(
                text(row, "provinceCode"),
                text(row, "provinceName"),
                text(row, "districtCode"),
                text(row, "districtName"),
                text(row, "wardCode"),
                text(row, "wardName"),
                row.containsKey("label") ? text(row, "label") : null);
    }

    public static Map<String, Object> area(ResolvedLocation.Area area) {
        var out =
                m(
                        "provinceCode",
                        area.provinceCode(),
                        "provinceName",
                        area.provinceName(),
                        "districtCode",
                        area.districtCode(),
                        "districtName",
                        area.districtName(),
                        "wardCode",
                        area.wardCode(),
                        "wardName",
                        area.wardName());
        if (area.label() != null) out.put("label", area.label());
        return out;
    }

    public static Map<String, Object> resolved(ResolvedLocation location) {
        var out = area(location.area());
        out.put("datasetVersion", location.datasetVersion());
        if (location.v2())
            out.putAll(
                    m(
                            "addressVersion",
                            "v2",
                            "carrierLegacyWardCode",
                            location.carrierArea() == null ? "" : location.carrierArea().wardCode(),
                            "carrierAddress",
                            location.carrierArea() == null ? null : area(location.carrierArea())));
        return out;
    }
}
