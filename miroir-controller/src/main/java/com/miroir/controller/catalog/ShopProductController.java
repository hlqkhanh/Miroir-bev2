package com.miroir.controller.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.*;
import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.application.media.MediaPort;
import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ImageUploadResponse;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
@RequestMapping("/api/shop-products")
public class ShopProductController {

    private final ProductSupport products;

    private final MediaPort media;

    private final ResponseMapper responses;

    public ShopProductController(
        ProductSupport products,
        MediaPort media,
        ResponseMapper responses
    ) {
        this.products = products;
        this.media = media;
        this.responses = responses;
    }

    @GetMapping({"", "/"})
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<ProductResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            CatalogFilterQuery.class
        );
        var productData = products.list(principal.id(), query);
        List<ProductResponse> productResponses = responses.list(productData, ProductResponse.class);
        return ResultUtil.data(productResponses);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> get(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.get(principal.id(), id);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PostMapping({"", "/"})
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ProductResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody ProductEditCommand command
    ) {
        require(
            command.variants() == null || command.variants().stream().noneMatch(Objects::isNull),
            400,
            "Variant items must not be null."
        );
        var productData = products.save(principal.id(), null, command);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse, 201);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> update(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @RequestBody ProductEditCommand command
    ) {
        require(
            command.variants() == null || command.variants().stream().noneMatch(Objects::isNull),
            400,
            "Variant items must not be null."
        );
        var productData = products.save(principal.id(), id, command);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @DeleteMapping("/{id}/image")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> clearImage(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.clear(principal.id(), id, null);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @DeleteMapping("/{id}/variants/{variantId}/cost-price")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> clearCost(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @PathVariable String variantId
    ) {
        var productData = products.clear(principal.id(), id, variantId);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PatchMapping("/{id}/archive")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> archive(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.status(principal.id(), id, "archived");
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PatchMapping("/{id}/restore")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> restore(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.status(principal.id(), id, "draft");
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> trash(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.status(principal.id(), id, "trashed");
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PostMapping("/upload-image")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ImageUploadResponse> image(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestPart("image") MultipartFile file
    ) {
        String owner = principal.id();
        products.activeOwner(owner);
        var uploaded = media.upload(HttpUploads.file(file));
        return ResultUtil.data(new ImageUploadResponse(uploaded.url(), uploaded.publicId()), 201);
    }
}
