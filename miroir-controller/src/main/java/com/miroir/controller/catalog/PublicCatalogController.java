package com.miroir.controller.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.PublicCatalogSupport;
import com.miroir.application.catalog.CatalogReadCache;
import com.miroir.application.catalog.CatalogCacheKeys;
import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.catalog.command.ProductReviewCommand;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.controller.catalog.response.ReviewResultResponse;
import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.styling.response.OutfitsResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class PublicCatalogController {

    private final PublicCatalogSupport catalog;

    private final ResponseMapper responses;

    private final CatalogReadCache cache;

    private final CatalogSupport catalogQueries;

    public PublicCatalogController(
        PublicCatalogSupport publicCatalogSupport,
        ResponseMapper responseMapper,
        CatalogReadCache cache,
        CatalogSupport catalogQueries
    ) {
        catalog = publicCatalogSupport;
        responses = responseMapper;
        this.cache = cache;
        this.catalogQueries = catalogQueries;
    }

    @GetMapping("/api/catalog/shops/{shopId}")
    public ResultMessage<ShopResponse> shop(@PathVariable String shopId) {
        ShopResponse shopResponse = cache.get(
            CatalogCacheKeys.shop(shopId),
            responses.cacheCodec(ShopResponse.class),
            () -> responses.read(catalog.shop(shopId), ShopResponse.class)
        );
        return ResultUtil.data(shopResponse);
    }

    @GetMapping("/api/catalog/outfits")
    public ResultMessage<OutfitsResponse> outfits(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            CatalogFilterQuery.class
        );
        var responsePayload = cache.get(
            CatalogCacheKeys.listing("outfits", query, catalogQueries),
            responses.cacheCodec(OutfitsResponse.class),
            () -> responses.payload(catalog.outfits(query), OutfitsResponse.class)
        );
        return ResultUtil.data(responsePayload);
    }

    @PostMapping("/api/catalog/products/{productId}/feedback")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ReviewResultResponse> feedback(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String productId,
        @RequestBody ProductReviewCommand command
    ) {
        var account = principal.account();
        var responsePayload = responses.payload(
            catalog.feedback(account.id(), productId, command),
            ReviewResultResponse.class
        );
        return ResultUtil.data(responsePayload, 201);
    }
}
