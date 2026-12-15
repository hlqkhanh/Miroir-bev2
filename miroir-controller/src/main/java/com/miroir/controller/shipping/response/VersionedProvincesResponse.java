package com.miroir.controller.shipping.response;

import java.util.List;

public record VersionedProvincesResponse(String datasetVersion, List<LocationResponse> provinces) {}
