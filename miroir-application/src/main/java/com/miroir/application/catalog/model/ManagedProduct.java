package com.miroir.application.catalog.model;

import com.miroir.application.catalog.command.VariantInput;
import com.miroir.domain.shared.Change;

import java.util.List;
import java.util.Objects;

/** Stored data needed to edit a product. BSON/JSON encoding belongs to the adapter. */
public record ManagedProduct(String id, String shopId, List<StoredVariant> variants) {
    public ManagedProduct {
        variants = List.copyOf(variants);
    }

    public static ManagedProduct empty() {
        return new ManagedProduct(null, null, List.of());
    }

    public List<VariantInput> mergeVariants(List<VariantInput> patches) {
        return patches.stream()
                .map(
                        patch ->
                                variants.stream()
                                        .filter(before -> before.matchesPatch(patch))
                                        .findFirst()
                                        .map(before -> before.input().overlay(patch))
                                        .orElse(patch))
                .toList();
    }

    public Change<Long> previousCost(String id, String sku) {
        return variants.stream()
                .filter(
                        before ->
                                Objects.equals(before.input().id(), id)
                                        || Objects.equals(before.input().sku(), sku))
                .findFirst()
                .map(StoredVariant::costPrice)
                .orElse(Change.unchanged());
    }

    public record StoredVariant(VariantInput input, Change<Long> costPrice) {
        boolean matchesPatch(VariantInput patch) {
            return patch.id() != null
                            && !patch.id().isBlank()
                            && Objects.equals(input.id(), patch.id())
                    || patch.sku() != null
                            && !patch.sku().isBlank()
                            && input.sku() != null
                            && input.sku().equalsIgnoreCase(patch.sku().trim());
        }
    }
}
