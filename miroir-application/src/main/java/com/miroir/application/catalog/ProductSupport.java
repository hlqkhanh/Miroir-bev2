package com.miroir.application.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.application.catalog.model.ManagedProduct;
import com.miroir.application.catalog.model.ProductChanges;
import com.miroir.application.catalog.query.CatalogFilterQuery;
import com.miroir.application.catalog.usecase.*;
import com.miroir.application.shared.ApiFailure;
import com.miroir.application.shared.DomainFailures;
import com.miroir.domain.catalog.model.Product;
import com.miroir.domain.catalog.model.ProductPrice;

import java.time.Instant;
import java.util.*;

public final class ProductSupport {
    private final ProductManagementQueries queries;
    private final CatalogSupport catalog;
    private final ClearProductFieldUseCase clearField;
    private final SaveProductUseCase saveProduct;
    private final ChangeProductStatusUseCase changeStatus;
    private final DeleteProductUseCase deleteProduct;

    public ProductSupport(
            ProductManagementQueries queries,
            CatalogSupport catalog,
            ClearProductFieldUseCase clearField,
            SaveProductUseCase saveProduct,
            ChangeProductStatusUseCase changeStatus,
            DeleteProductUseCase deleteProduct) {
        this.queries = queries;
        this.catalog = catalog;
        this.clearField = clearField;
        this.saveProduct = saveProduct;
        this.changeStatus = changeStatus;
        this.deleteProduct = deleteProduct;
    }

    private ProductManagementQueries.Shop ownerShop(String ownerId) {
        return queries.shopForOwner(ownerId)
                .orElseThrow(() -> new ApiFailure(404, "Shop was not found."));
    }

    private ManagedProduct owned(String ownerId, String id) {
        return queries.ownedProduct(ownerShop(ownerId).id(), id)
                .orElseThrow(() -> new ApiFailure(404, "Product was not found."));
    }

    public void activeOwner(String ownerId) {
        if (queries.subscription(ownerId)
                .filter(subscription -> subscription.active(Instant.now()))
                .isEmpty())
            throw new ApiFailure(
                    403,
                    "Active shop owner subscription is required.",
                    m("subscriptionRequired", true, "planCode", "STARTER_A"));
    }

    public Map<String, Object> clear(String ownerId, String productId, String variantId) {
        activeOwner(ownerId);
        var product = owned(ownerId, productId);
        return catalog.publicProduct(
                clearField.execute(product.shopId(), productId, variantId), true);
    }

    public List<Map<String, Object>> list(String ownerId, CatalogFilterQuery query) {
        var shop = queries.shopForOwner(ownerId).orElse(null);
        if (shop == null
                || !str(query.shopId()).isBlank() && !Objects.equals(query.shopId(), shop.id()))
            return List.of();
        return queries.listPresentations(shop.id(), query).stream()
                .map(row -> catalog.publicProduct(row, true))
                .toList();
    }

    public Map<String, Object> save(String ownerId, String productId, ProductEditCommand command) {
        activeOwner(ownerId);
        boolean create = productId == null;
        var shop = ownerShop(ownerId);
        if (create && !str(command.shopId()).isBlank())
            require(Objects.equals(shop.id(), command.shopId()), 404, "Shop was not found.");
        var previous = create ? ManagedProduct.empty() : owned(ownerId, productId);
        if (!create && command.variants() != null)
            command = command.withVariants(previous.mergeVariants(command.variants()));

        var normalized = ProductInputNormalizer.normalize(command, !create, false);
        require(normalized.errors().isEmpty(), 400, String.join(" ", normalized.errors()));
        var changes = normalized.changes();
        String publication = changes.status().specified() ? changes.status().value() : "";
        DomainFailures.translate(
                () -> {
                    Product.validatePublication(publication, shop.active());
                    return null;
                });
        if (changes.variants().specified()) {
            var lines = new ArrayList<ProductChanges.Variant>();
            for (var original : changes.variants().value()) {
                var variant = original;
                if (!create && !variant.costPrice().specified()) {
                    var cost = previous.previousCost(variant.id(), variant.sku());
                    if (cost.specified()) variant = variant.withCost(cost);
                }
                String excluded = create ? (command.id() == null ? "" : command.id()) : productId;
                require(
                        !queries.skuUsedByAnotherProduct(shop.id(), excluded, variant.sku()),
                        409,
                        "SKU is already used in this shop: " + variant.sku() + ".");
                lines.add(variant);
            }
            changes = changes.withVariants(lines);
        }
        String nextId =
                create ? (str(command.id()).isBlank() ? id() : command.id().trim()) : productId;
        if (create) require(!queries.productIdExists(nextId), 409, "Product id is already used.");
        boolean embedding =
                command.name() != null
                        || command.category() != null
                        || command.description() != null
                        || command.colors() != null
                        || command.styleTags() != null
                        || command.occasionTags() != null
                        || command.gender() != null
                        || command.fitType() != null;
        var edit =
                new Product.Edit(
                        changes.name().specified() ? changes.name().value() : null,
                        changes.price().specified()
                                ? new ProductPrice(changes.price().value())
                                : null,
                        changes.status().specified() ? changes.status().value() : null,
                        embedding);
        return catalog.publicProduct(
                saveProduct.execute(
                        nextId, shop.id(), edit, create, shop.active(), Instant.now(), changes),
                true);
    }

    public Map<String, Object> status(String ownerId, String id, String status) {
        var product = owned(ownerId, id);
        return catalog.publicProduct(changeStatus.execute(id, product.shopId(), status), true);
    }

    public Map<String, Object> get(String ownerId, String id) {
        return catalog.publicProduct(queries.productPresentation(owned(ownerId, id).id()), true);
    }

    public Map<String, Object> hardDelete(String ownerId, String id) {
        var product = owned(ownerId, id);
        return catalog.publicProduct(deleteProduct.execute(id, product.shopId()), true);
    }
}
