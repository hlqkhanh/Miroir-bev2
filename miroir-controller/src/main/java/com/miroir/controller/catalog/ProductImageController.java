package com.miroir.controller.catalog;

import com.miroir.application.catalog.image.ProductImageService;
import com.miroir.application.catalog.image.ProductImageWork;
import com.miroir.application.catalog.image.ReviewProductImageCommand;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shop-products/{id}/image-ai")
public class ProductImageController {
    private final ProductImageService images;

    public ProductImageController(ProductImageService images) {
        this.images = images;
    }

    @GetMapping
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductImageWork.State> get(
            @AuthenticationPrincipal AuthenticatedAccount principal, @PathVariable String id) {
        return ResultUtil.data(images.get(principal.id(), id));
    }

    @PostMapping
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductImageWork.State> request(
            @AuthenticationPrincipal AuthenticatedAccount principal, @PathVariable String id) {
        return ResultUtil.data(images.request(principal.id(), id));
    }

    @PostMapping("/apply")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductImageWork.State> apply(
            @AuthenticationPrincipal AuthenticatedAccount principal,
            @PathVariable String id,
            @RequestBody ReviewProductImageCommand command) {
        return ResultUtil.data(images.apply(principal.id(), id, command));
    }

    @PostMapping("/dismiss")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductImageWork.State> dismiss(
            @AuthenticationPrincipal AuthenticatedAccount principal,
            @PathVariable String id,
            @RequestBody ReviewProductImageCommand command) {
        return ResultUtil.data(images.dismiss(principal.id(), id, command));
    }
}
