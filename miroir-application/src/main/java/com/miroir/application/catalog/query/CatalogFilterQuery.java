package com.miroir.application.catalog.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CatalogFilterQuery(
        String shopId,
        String category,
        String gender,
        String minPrice,
        String maxPrice,
        String search,
        String page,
        String limit,
        String status) {}
