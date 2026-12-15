package com.miroir.application.identity.usecase;

import com.miroir.application.identity.ShopDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.Shop;
import com.miroir.domain.identity.repository.ShopRepository;

import java.time.Instant;

public class CreateShopUseCase {

    private final ShopRepository shops;

    private final ShopDetailsPort details;

    public CreateShopUseCase(ShopRepository shops, ShopDetailsPort details) {
        this.shops = shops;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Shop execute(
            String owner,
            String name,
            String slug,
            String status,
            com.miroir.application.identity.model.ShopAttributes attributes) {
        return DomainFailures.translate(
                () -> {
                    Shop.validateNewName(name);
                    ApiFailure.require(
                            !shops.ownerHasShop(owner), 409, "This shop owner already has a shop.");
                    var shop = Shop.create(owner, name, slug, status, Instant.now());
                    ApiFailure.require(
                            !shops.slugUsed(shop.slug(), null), 409, "Shop slug is already used.");
                    shops.save(shop);
                    details.applyAttributes(shop.id(), attributes);
                    return shop;
                });
    }
}
