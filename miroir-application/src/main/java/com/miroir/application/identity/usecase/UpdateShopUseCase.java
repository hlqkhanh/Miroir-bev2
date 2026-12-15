package com.miroir.application.identity.usecase;

import com.miroir.application.identity.ShopDetailsPort;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.identity.repository.ShopRepository;

import java.time.Instant;

public class UpdateShopUseCase {

    public record Changes(String name, String slug, String status, BankTransferEdit bank) {}

    private final ShopRepository shops;

    private final ShopDetailsPort details;

    public UpdateShopUseCase(ShopRepository shops, ShopDetailsPort details) {
        this.shops = shops;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Shop execute(
            String owner,
            String id,
            Changes edit,
            com.miroir.application.identity.model.ShopAttributes attributes) {
        return DomainFailures.translate(
                () -> {
                    var shop =
                            shops.findById(id)
                                    .orElseThrow(() -> new ApiFailure(404, "Shop was not found."));
                    shop.requireOwner(owner);
                    if (edit.name() != null) shop.rename(edit.name());
                    if (edit.slug() != null) {
                        shop.changeSlug(edit.slug());
                        ApiFailure.require(
                                !shops.slugUsed(shop.slug(), id),
                                409,
                                "Shop slug is already used.");
                    }
                    if (edit.bank() != null) shop.configureBank(edit.bank().apply(shop.bank()));
                    if (edit.status() != null) shop.changeStatus(edit.status());
                    shop.touched(Instant.now());
                    shops.save(shop);
                    details.applyAttributes(id, attributes);
                    return shop;
                });
    }
}
