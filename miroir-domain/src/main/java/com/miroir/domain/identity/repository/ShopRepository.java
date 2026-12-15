package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.Shop;

import java.util.Optional;

public interface ShopRepository {
    Optional<Shop> findById(String id);

    Optional<Shop> findByOwnerId(String ownerId);

    boolean ownerHasShop(String ownerId);

    boolean slugUsed(String slug, String excludingShopId);

    void save(Shop shop);
}
