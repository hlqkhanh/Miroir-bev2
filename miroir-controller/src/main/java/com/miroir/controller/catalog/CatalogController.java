package com.miroir.controller.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.*;
import com.miroir.application.catalog.model.ProductView;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.application.catalog.usecase.*;
import com.miroir.application.reporting.AnalyticsProjectionPort;
import com.miroir.controller.catalog.response.CatalogProductsResponse;
import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;

import com.miroir.controller.shared.response.ResultUtil;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/catalog")
public final class CatalogController {

    private final CatalogSupport catalog;

    private final AnalyticsProjectionPort projections;

    private final ResponseMapper responses;

    private final CatalogReadCache cache;

    public CatalogController(
        CatalogSupport catalog,
        ResponseMapper responses,
        AnalyticsProjectionPort projections,
        CatalogReadCache cache
    ) {
        this.projections = projections;
        this.catalog = catalog;
        this.responses = responses;
        this.cache = cache;
    }

    @GetMapping("/products")
    public ResultMessage<CatalogProductsResponse> products(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            CatalogFilterQuery.class
        );
        var payload = cache.get(
            CatalogCacheKeys.listing("products", query, catalog),
            responses.cacheCodec(CatalogProductsResponse.class),
            () -> responses.payload(
                new ListCatalogProductsUseCase(catalog).execute(query),
                CatalogProductsResponse.class
            )
        );
        return ResultUtil.data(payload);
    }

    @GetMapping("/products/{productId}")
    public ResultMessage<ProductResponse> product(@PathVariable String productId) {
        ProductResponse product = cache.getHotProduct(
            productId,
            responses.cacheCodec(ProductResponse.class),
            () -> responses.read(
                new GetCatalogProductUseCase(catalog).execute(productId),
                ProductResponse.class
            )
        );
        new RecordProductViewUseCase(projections).execute(new ProductView(
            productId,
            product.shop.id,
            product.category,
            product.includes("styleTags") ? product.styleTags : List.of(),
            product.includes("colors") ? product.colors : List.of()
        ));
        return ResultUtil.data(product);
    }
}
