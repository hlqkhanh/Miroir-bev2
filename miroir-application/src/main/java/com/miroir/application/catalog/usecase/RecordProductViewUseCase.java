package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.model.ProductView;
import com.miroir.application.reporting.AnalyticsProjectionPort;

import static com.miroir.domain.shared.Values.*;

/** Runs per HTTP request, outside the cached product-data loader. */
public final class RecordProductViewUseCase {
    private final AnalyticsProjectionPort projections;

    public RecordProductViewUseCase(AnalyticsProjectionPort projections) {
        this.projections = projections;
    }

    public void execute(ProductView view) {
        projections.appendShopEvent(m(
                "id", id(),
                "eventType", "product_view",
                "shopId", view.shopId(),
                "productId", view.productId(),
                "metadata", m(
                        "source", "catalog_product_detail",
                        "category", view.category(),
                        "productStyleTags", view.styleTags(),
                        "productColors", view.colors()),
                "createdAt", now()));
    }
}
