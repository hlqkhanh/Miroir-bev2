package com.miroir.application.identity.usecase;

import com.miroir.domain.identity.repository.FavoritesRepository;
import com.miroir.application.shared.*;
import java.util.List;

public final class ToggleFavoriteUseCase {
    private final FavoritesRepository favorites;

    public ToggleFavoriteUseCase(FavoritesRepository favorites) {
        this.favorites = favorites;
    }

    public List<String> execute(String user, String product, boolean available) {
        return DomainFailures.translate(
                () -> {
                    var root =
                            favorites
                                    .find(user)
                                    .orElseThrow(() -> new ApiFailure(404, "User not found"));
                    boolean add = root.toggle(product, available);
                    favorites.change(user, product, add);
                    return favorites.find(user).orElseThrow().ids();
                });
    }
}
