package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.Favorites;
import java.util.Optional;

public interface FavoritesRepository {
    Optional<Favorites> find(String userId);

    void change(String userId, String productId, boolean add);
}
