package com.miroir.application.catalog.image;

import com.miroir.domain.catalog.model.ProductImageSuggestions;

import java.time.Instant;
import java.util.List;

public record ReviewProductImageCommand(
        String imageVersion,
        Instant expectedUpdatedAt,
        List<String> fields,
        ProductImageSuggestions values) {}
