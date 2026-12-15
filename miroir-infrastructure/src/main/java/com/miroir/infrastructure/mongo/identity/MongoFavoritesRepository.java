package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.domain.identity.repository.FavoritesRepository;
import com.miroir.domain.identity.model.Favorites;
import java.util.*;

public final class MongoFavoritesRepository implements FavoritesRepository {
    private final Store store;

    public MongoFavoritesRepository(Store store) {
        this.store = store;
    }

    public Optional<Favorites> find(String user) {
        var row = store.one("users", m("id", user));
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new Favorites(
                                user,
                                arr(row.get("favoriteProductIds")).stream()
                                        .map(com.miroir.domain.shared.Values::str)
                                        .toList()));
    }

    public void change(String user, String product, boolean add) {
        store.update(
                "users",
                m("id", user),
                m(add ? "$addToSet" : "$pull", m("favoriteProductIds", product)),
                false,
                false);
    }
}
