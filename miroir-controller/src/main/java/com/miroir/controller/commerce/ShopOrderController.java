package com.miroir.controller.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.OrderEffects;
import com.miroir.application.commerce.OrderSupport;
import com.miroir.application.commerce.command.OrderActionCommand;
import com.miroir.application.commerce.query.OrderFilterQuery;
import com.miroir.controller.commerce.response.OrderResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/shop-orders")
public class ShopOrderController {

    private final OrderSupport orders;

    private final OrderEffects effects;

    private final ResponseMapper responses;

    public ShopOrderController(
        OrderSupport orders,
        ResponseMapper responses,
        OrderEffects effects
    ) {
        this.effects = effects;
        this.orders = orders;
        this.responses = responses;
    }

    @GetMapping({"", "/"})
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<OrderResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), OrderFilterQuery.class);
        var orderData = orders.list(principal.id(), true, query);
        List<OrderResponse> orderResponses = responses.list(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponses);
    }

    @GetMapping("/{orderId}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<OrderResponse> get(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId
    ) {
        var orderData = orders.get(principal.id(), true, orderId);
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }

    @PatchMapping("/{orderId}/status")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<OrderResponse> status(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestBody OrderActionCommand command
    ) {
        var orderData = effects.status(
            orders.transition(principal.id(), orderId, str(command.status()), str(command.reason())),
            str(command.status())
        );
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }

    @PatchMapping("/{orderId}/cancellation")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<OrderResponse> decision(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestBody OrderActionCommand command
    ) {
        var orderData = orders.decideCancellation(
            principal.id(),
            orderId,
            Boolean.TRUE.equals(command.approved()),
            str(command.reason())
        );
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }

    @PatchMapping(path = "/{orderId}/payment", consumes = "application/json")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<OrderResponse> payment(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestBody OrderActionCommand command
    ) {
        var orderData = effects.commission(
            orders.payment(
                principal.id(),
                orderId,
                str(command.action()),
                str(command.reason()),
                null
            )
        );
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }
}
