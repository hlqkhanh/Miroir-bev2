package com.miroir.controller.shipping.response;

import java.util.List;

public record VersionedWardsResponse(String datasetVersion, List<LocationResponse> wards) {}
