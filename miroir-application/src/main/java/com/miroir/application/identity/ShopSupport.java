package com.miroir.application.identity;

import static com.miroir.domain.shared.Values.str;

import com.miroir.application.identity.command.*;
import com.miroir.application.identity.model.ShopAttributes;
import com.miroir.application.identity.usecase.*;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.identity.repository.ShopRepository;

import java.util.*;

public final class ShopSupport {
    private final ShopRepository shops;
    private final ShopQueries queries;
    private final CreateShopUseCase createShop;
    private final UpdateShopUseCase updateShop;

    public ShopSupport(
            ShopRepository shops,
            ShopQueries queries,
            CreateShopUseCase createShop,
            UpdateShopUseCase updateShop) {
        this.shops = shops;
        this.queries = queries;
        this.createShop = createShop;
        this.updateShop = updateShop;
    }

    public List<Map<String, Object>> list(String ownerId) {
        return queries.presentationsForOwner(ownerId);
    }

    public Shop ownerShop(String ownerId) {
        return shops.findByOwnerId(ownerId)
                .orElseThrow(() -> new ApiFailure(404, "Shop was not found."));
    }

    private Shop owned(String ownerId, String shopId) {
        var shop =
                shops.findById(shopId)
                        .orElseThrow(() -> new ApiFailure(404, "Shop was not found."));
        return DomainFailures.translate(
                () -> {
                    shop.requireOwner(ownerId);
                    return shop;
                });
    }

    public Map<String, Object> create(String ownerId, ShopEditCommand command) {
        var shop =
                createShop.execute(
                        ownerId,
                        str(command.name()),
                        str(command.slug()),
                        str(command.status()),
                        ShopAttributes.normalize(command, true));
        return queries.presentation(shop.id());
    }

    public Map<String, Object> update(String ownerId, String shopId, ShopEditCommand command) {
        owned(ownerId, shopId);
        BankTransferEdit bank = null;
        if (command.paymentSettings() != null) {
            var input = command.paymentSettings();
            bank =
                    new BankTransferEdit(
                            Boolean.TRUE.equals(input.bankTransferEnabled()),
                            input.bankName() == null ? null : input.bankName().trim(),
                            input.accountHolder() == null ? null : input.accountHolder().trim(),
                            input.accountNumber() == null ? null : input.accountNumber().trim(),
                            input.qrImageUrl() == null ? null : input.qrImageUrl().trim(),
                            input.qrImagePublicId() == null
                                    ? null
                                    : input.qrImagePublicId().trim());
        }
        var edit =
                new UpdateShopUseCase.Changes(
                        command.name(), command.slug(), command.status(), bank);
        var shop =
                updateShop.execute(ownerId, shopId, edit, ShopAttributes.normalize(command, false));
        return queries.presentation(shop.id());
    }
}
