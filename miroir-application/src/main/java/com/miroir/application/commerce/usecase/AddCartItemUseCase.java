package com.miroir.application.commerce.usecase;

import com.miroir.domain.commerce.model.*;
import com.miroir.domain.commerce.repository.CartRepository;
import com.miroir.domain.inventory.*;
import com.miroir.domain.shared.DomainViolation;

import java.time.Instant;
import java.util.function.Predicate;

public class AddCartItemUseCase {

    private final CartRepository carts;

    private final InventoryRepository stock;

    private final Predicate<String> eligible;

    public AddCartItemUseCase(
            CartRepository carts, InventoryRepository stock, Predicate<String> eligible) {
        this.carts = carts;
        this.stock = stock;
        this.eligible = eligible;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String user, String product, String variant, long quantity) {
        {
            var item =
                    stock.find(product, variant)
                            .filter(InventoryItem::active)
                            .orElseThrow(
                                    () ->
                                            new DomainViolation(
                                                    DomainViolation.Kind.NOT_FOUND,
                                                    "Product variant is not available."));
            item.assertAvailable(quantity);
            DomainViolation.require(
                    eligible.test(item.shopId()),
                    DomainViolation.Kind.CONFLICT,
                    "Shop subscription is inactive.");
            Instant now = Instant.now();
            var cart = carts.findByUserId(user).orElseGet(() -> Cart.empty(user, now));
            cart.add(product, variant, quantity, item.available(), now);
            carts.save(cart);
            return;
        }
    }
}
