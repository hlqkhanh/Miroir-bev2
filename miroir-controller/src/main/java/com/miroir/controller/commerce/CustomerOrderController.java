package com.miroir.controller.commerce;

import static com.miroir.domain.shared.Values.*;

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
@RequestMapping("/api/orders/me")
public class CustomerOrderController {

    private final OrderSupport orders;

    private final ResponseMapper responses;

    public CustomerOrderController(
        OrderSupport orders,
        ResponseMapper responses
    ) {
        this.orders = orders;
        this.responses = responses;
    }

    @GetMapping
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<OrderResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), OrderFilterQuery.class);
        var orderData = orders.list(principal.id(), false, query);
        List<OrderResponse> orderResponses = responses.list(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponses);
    }

    @GetMapping("/{orderId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<OrderResponse> get(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId
    ) {
        var orderData = orders.get(principal.id(), false, orderId);
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }

    @PostMapping("/{orderId}/cancel")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<OrderResponse> cancel(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestBody OrderActionCommand command
    ) {
        var orderData = orders.cancel(principal.id(), orderId, str(command.reason()));
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }
}
