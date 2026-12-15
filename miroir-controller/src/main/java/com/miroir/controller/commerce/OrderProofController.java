package com.miroir.controller.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.OrderEffects;
import com.miroir.application.commerce.OrderSupport;
import com.miroir.application.media.MediaPort;
import com.miroir.controller.commerce.response.OrderResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class OrderProofController {

    private final OrderSupport orders;

    private final MediaPort media;

    private final OrderEffects effects;

    private final ResponseMapper responses;

    public OrderProofController(
        OrderSupport orders,
        MediaPort media,
        ResponseMapper responses,
        OrderEffects effects
    ) {
        this.effects = effects;
        this.orders = orders;
        this.media = media;
        this.responses = responses;
    }

    private com.miroir.application.media.EvidenceImage proof(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        var uploaded = media.upload(HttpUploads.file(file));
        return com.miroir.application.media.EvidenceImage.from(uploaded);
    }

    @PostMapping("/api/orders/me/{orderId}/transfer-reported")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<OrderResponse> transfer(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestPart(value = "image", required = false) MultipartFile file
    ) {
        var actor = principal.account();
        var orderData = orders.reportTransfer(actor.id(), orderId, proof(file));
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }

    @PatchMapping(path = "/api/shop-orders/{orderId}/payment", consumes = "multipart/form-data")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<OrderResponse> payment(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestParam String action,
        @RequestParam(defaultValue = "") String reason,
        @RequestPart(value = "image", required = false) MultipartFile file
    ) {
        var actor = principal.account();
        var orderData = effects.commission(
            orders.payment(actor.id(), orderId, action, reason, proof(file))
        );
        OrderResponse orderResponse = responses.read(orderData, OrderResponse.class);
        return ResultUtil.data(orderResponse);
    }
}
