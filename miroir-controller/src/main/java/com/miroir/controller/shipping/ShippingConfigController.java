package com.miroir.controller.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shipping.ShippingConfigSupport;
import com.miroir.application.shipping.command.ShippingConfigurationCommand;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.shipping.response.ShippingConfigurationResponse;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/shipping-configs")
public class ShippingConfigController {

    private final ShippingConfigSupport configs;

    private final ResponseMapper responses;

    public ShippingConfigController(
        ShippingConfigSupport shippingConfigSupport,
        ResponseMapper responseMapper
    ) {
        configs = shippingConfigSupport;
        responses = responseMapper;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<ShippingConfigurationResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(required = false) String addressVersion
    ) {
        var shippingConfigurationData = configs.list(principal.id(), "v2".equals(addressVersion));
        List<ShippingConfigurationResponse> shippingConfigurationResponses = responses.list(
            shippingConfigurationData,
            ShippingConfigurationResponse.class
        );
        return ResultUtil.data(shippingConfigurationResponses);
    }

    @PutMapping("/me/{provider}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShippingConfigurationResponse> save(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String provider,
        @RequestBody ShippingConfigurationCommand command
    ) {
        var shippingConfigurationData = configs.save(principal.id(), provider, command);
        ShippingConfigurationResponse shippingConfigurationResponse = responses.read(
            shippingConfigurationData,
            ShippingConfigurationResponse.class
        );
        return ResultUtil.data(shippingConfigurationResponse);
    }
}
