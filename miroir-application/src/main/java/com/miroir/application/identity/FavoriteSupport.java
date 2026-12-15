package com.miroir.application.identity;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.shared.*;

import java.util.*;

public final class FavoriteSupport {

    private final ReadStore store;

    private final com.miroir.application.identity.usecase.ToggleFavoriteUseCase toggleFavorite;

    private final com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase
            deleteCustomer;

    private final CatalogSupport catalog;

    public FavoriteSupport(
            ReadStore s,
            CatalogSupport c,
            com.miroir.domain.identity.repository.FavoritesRepository favorites,
            com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase
                    transactionalDeleteCustomerAccountUseCase) {
        store = s;
        toggleFavorite =
                new com.miroir.application.identity.usecase.ToggleFavoriteUseCase(favorites);
        deleteCustomer = transactionalDeleteCustomerAccountUseCase;
        catalog = c;
    }

    public List<Object> toggle(String userId, String productId) {
        var p = store.one("products", m("id", productId, "status", "published"));
        boolean available =
                p != null
                        && catalog.eligibleShops().stream()
                                .anyMatch(shop -> Objects.equals(shop.get("id"), p.get("shopId")));
        return new ArrayList<>(toggleFavorite.execute(userId, productId, available));
    }

    public List<Map<String, Object>> list(String userId) {
        var u = store.one("users", m("id", userId));
        require(u != null, 404, "User not found");
        var shops = catalog.eligibleShops();
        var ids = shops.stream().map(s -> s.get("id")).toList();
        var products =
                catalog.sold(
                        store.find(
                                "products",
                                m(
                                        "id",
                                        m("$in", arr(u.get("favoriteProductIds"))),
                                        "status",
                                        "published",
                                        "shopId",
                                        m("$in", ids)),
                                m(),
                                0,
                                0));
        return products.stream()
                .map(
                        p -> {
                            var out = catalog.publicProduct(p, false);
                            out.put(
                                    "shop",
                                    shops.stream()
                                            .filter(s -> s.get("id").equals(p.get("shopId")))
                                            .map(catalog::publicShop)
                                            .findFirst()
                                            .orElse(null));
                            return out;
                        })
                .toList();
    }

    public void deleteUser(String id) {
        deleteCustomer.execute(id);
    }
}
