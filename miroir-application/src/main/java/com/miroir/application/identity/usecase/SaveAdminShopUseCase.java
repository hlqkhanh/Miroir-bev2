package com.miroir.application.identity.usecase;

import com.miroir.application.identity.ShopDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.Shop;
import com.miroir.domain.identity.repository.ShopRepository;

import java.time.Instant;

/** Admin controller performs account assignment checks; aggregate mutations remain shared. */
public class SaveAdminShopUseCase {

    public record Edit(
            String name, String slug, String status, boolean ownerChanged, String ownerId) {}

    private final ShopRepository shops;

    private final ShopDetailsPort details;

    public SaveAdminShopUseCase(ShopRepository shops, ShopDetailsPort details) {
        this.shops = shops;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Shop execute(
            String id, Edit edit, com.miroir.application.identity.model.ShopAttributes attributes) {
        return DomainFailures.translate(
                () -> {
                    Shop shop;
                    if (id == null)
                        shop =
                                Shop.administrativeCreate(
                                        edit.ownerId(),
                                        edit.name(),
                                        edit.slug(),
                                        edit.status(),
                                        Instant.now());
                    else {
                        shop =
                                shops.findById(id)
                                        .orElseThrow(
                                                () -> new ApiFailure(404, "Shop was not found."));
                        if (edit.name() != null) shop.rename(edit.name());
                        if (edit.slug() != null) shop.changeSlug(edit.slug());
                        if (edit.ownerChanged()) shop.assignOwner(edit.ownerId());
                        if (edit.status() != null) shop.changeStatus(edit.status());
                        shop.touched(Instant.now());
                    }
                    shops.save(shop);
                    details.applyAttributes(shop.id(), attributes);
                    return shop;
                });
    }
}
