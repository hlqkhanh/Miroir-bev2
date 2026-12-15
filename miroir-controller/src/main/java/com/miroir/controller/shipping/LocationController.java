package com.miroir.controller.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shipping.LocationsPort;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.shipping.response.LocationResponse;
import com.miroir.controller.shipping.response.VersionedProvincesResponse;
import com.miroir.controller.shipping.response.VersionedWardsResponse;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/locations")
public final class LocationController {

    private final LocationsPort locations;

    private final ResponseMapper responses;

    public LocationController(
        LocationsPort locations,
        ResponseMapper responses
    ) {
        this.locations = locations;
        this.responses = responses;
    }

    @GetMapping("/v2/provinces")
    public ResultMessage<VersionedProvincesResponse> provinces() {
        return ResultUtil.data(
            new VersionedProvincesResponse(
                locations.version(),
                responses.list(locations.provinces(true), LocationResponse.class)
            )
        );
    }

    @GetMapping("/v2/provinces/{provinceCode}/wards")
    public ResultMessage<VersionedWardsResponse> wards(@PathVariable String provinceCode) {
        return ResultUtil.data(
            new VersionedWardsResponse(
                locations.version(),
                responses.list(locations.wards(provinceCode, true), LocationResponse.class)
            )
        );
    }

    @GetMapping("/v2/provinces/{provinceCode}/wards/{wardCode}/delivery-areas")
    public ResultMessage<List<LocationResponse>> areas(
        @PathVariable String provinceCode,
        @PathVariable String wardCode
    ) {
        var locationData = locations.deliveryAreas(provinceCode, wardCode);
        List<LocationResponse> locationResponses = responses.list(
            locationData,
            LocationResponse.class
        );
        return ResultUtil.data(locationResponses);
    }

    @GetMapping("/provinces")
    public ResultMessage<List<LocationResponse>> legacyProvinces() {
        var locationData = locations.provinces(false);
        List<LocationResponse> locationResponses = responses.list(
            locationData,
            LocationResponse.class
        );
        return ResultUtil.data(locationResponses);
    }

    @GetMapping("/provinces/{provinceCode}/districts")
    public ResultMessage<List<LocationResponse>> districts(@PathVariable String provinceCode) {
        var locationData = locations.districts(provinceCode);
        List<LocationResponse> locationResponses = responses.list(
            locationData,
            LocationResponse.class
        );
        return ResultUtil.data(locationResponses);
    }

    @GetMapping("/districts/{districtCode}/wards")
    public ResultMessage<List<LocationResponse>> legacyWards(@PathVariable String districtCode) {
        var locationData = locations.wards(districtCode, false);
        List<LocationResponse> locationResponses = responses.list(
            locationData,
            LocationResponse.class
        );
        return ResultUtil.data(locationResponses);
    }
}
