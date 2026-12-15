package com.miroir.application.shipping.model;

public record ResolvedLocation(boolean v2, String datasetVersion, Area area, Area carrierArea) {
    public record Area(
            String provinceCode,
            String provinceName,
            String districtCode,
            String districtName,
            String wardCode,
            String wardName,
            String label) {}
}
