package com.miroir.controller.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.CartSupport;
import com.miroir.application.commerce.command.CartAddressCommand;
import com.miroir.application.commerce.command.CartItemCommand;
import com.miroir.application.shared.*;
import com.miroir.controller.commerce.response.CartResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping({"/api/orders/cart", "/api/users/me/cart"})
public class CartController {

    private final CartSupport carts;

    private final ResponseMapper responses;

    public CartController(
        CartSupport carts,
        ResponseMapper responses
    ) {
        this.carts = carts;
        this.responses = responses;
    }

    @GetMapping
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<CartResponse> get(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var cartData = carts.enrich(principal.id(), null, false);
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse);
    }

    @PostMapping("/items")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<CartResponse> add(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody CartItemCommand command
    ) {
        var cartData = carts.add(principal.id(), command);
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse, 201);
    }

    @PutMapping("/items/{productId}/{variantId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<CartResponse> change(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String productId,
        @PathVariable String variantId,
        @RequestBody CartItemCommand command
    ) {
        var cartData = carts.change(principal.id(), productId, variantId, command.quantity(), false);
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse);
    }

    @DeleteMapping("/items/{productId}/{variantId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<CartResponse> remove(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String productId,
        @PathVariable String variantId
    ) {
        var cartData = carts.change(principal.id(), productId, variantId, null, true);
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse);
    }

    @PatchMapping("/address")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<CartResponse> address(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody CartAddressCommand command
    ) {
        var cartData = carts.selectAddress(principal.id(), command.addressId());
        CartResponse cartResponse = responses.read(cartData, CartResponse.class);
        return ResultUtil.data(cartResponse);
    }
}
