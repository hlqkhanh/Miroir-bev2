package com.miroir.controller.commerce;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.*;
import com.miroir.application.commerce.command.BuyNowPreviewCommand;
import com.miroir.application.commerce.command.ShippingRatesCommand;
import com.miroir.application.commerce.usecase.*;
import com.miroir.application.shipping.ShippingPort;
import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.controller.commerce.dto.CheckoutRequest;
import com.miroir.controller.commerce.mapper.CheckoutRequestMapper;
import com.miroir.controller.commerce.response.CartResponse;
import com.miroir.controller.commerce.response.OrderResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.shipping.response.ShippingRateResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/orders")
public class CheckoutController {

    private final CartSupport carts;

    private final CheckoutUseCase checkout;

    private final ShippingPort shipping;

    private final ResponseMapper responses;

    public CheckoutController(
        CartSupport carts,
        CheckoutUseCase checkout,
        ShippingPort shipping,
        ResponseMapper responses
    ) {
        this.carts = carts;
        this.checkout = checkout;
        this.shipping = shipping;
        this.responses = responses;
    }

    @PostMapping("/checkout")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<List<OrderResponse>> checkout(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody CheckoutRequest body
    ) {
        var actor = principal.account();
        var orderData = checkout.execute(CheckoutRequestMapper.toCommand(body, actor.id()));
        List<OrderResponse> orderResponses = responses.list(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponses, 201);
    }

    @PostMapping("/buy-now/preview")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<CartResponse> preview(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody BuyNowPreviewCommand command
    ) {
        require(
            command.items() == null || command.items().stream().noneMatch(java.util.Objects::isNull),
            400,
            "Buy-now items must not be null."
        );
        var actor = principal.account();
        var cartData = carts.enrich(actor.id(), carts.buyNow(command.items()), false);
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse);
    }

    @PostMapping("/shipping-rates")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<ShippingRateResponse>> rates(
        @RequestBody ShippingRatesCommand command
    ) {
        require(
            !str(command.shopId()).isBlank() && !(command.deliveryAddress() == null),
            400,
            "Missing shopId or deliveryAddress"
        );
        var shippingRateData = shipping.rates(
            str(command.shopId()),
            number(command.itemsValue()),
            java.util.Objects.requireNonNullElseGet(
                command.deliveryAddress(),
                AddressEditCommand::empty
            ),
            (command.itemsWeight() != null) ? number(command.itemsWeight()) : 1000
        )
            .stream()
            .map(CheckoutController::rateResponse)
            .toList();
        List<ShippingRateResponse> shippingRateResponses = responses.list(
            shippingRateData,
            ShippingRateResponse.class
        );
        return ResultUtil.data(shippingRateResponses);
    }

    private static ShippingRateResponse rateResponse(
        com.miroir.application.shipping.model.ShippingRate rate
    ) {
        var response = new ShippingRateResponse();
        response.provider = rate.provider();
        response.service_id = rate.serviceId() == null ? null : rate.serviceId().toString();
        response.service_name = rate.serviceName();
        response.fee = rate.fee();
        response.expected_delivery_time = rate.expectedDeliveryTime();
        response.fieldsPresent(
            java.util.Set.of(
                "provider",
                "service_id",
                "service_name",
                "fee",
                "expected_delivery_time"
            )
        );
        if (rate.description() != null) {
            response.description = rate.description();
            response.includeFields("description");
        }
        return response;
    }
}
