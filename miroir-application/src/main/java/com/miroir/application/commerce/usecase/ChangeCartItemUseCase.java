package com.miroir.application.commerce.usecase;

import com.miroir.domain.commerce.repository.CartRepository;
import com.miroir.domain.inventory.*;
import com.miroir.domain.shared.DomainViolation;

import java.time.Instant;

public class ChangeCartItemUseCase {

    private final CartRepository carts;

    private final InventoryRepository stock;

    public ChangeCartItemUseCase(CartRepository carts, InventoryRepository stock) {
        this.carts = carts;
        this.stock = stock;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(
            String user, String product, String variant, long quantity, boolean remove) {
        {
            var cart =
                    carts.findByUserId(user)
                            .orElseThrow(
                                    () ->
                                            new DomainViolation(
                                                    DomainViolation.Kind.NOT_FOUND,
                                                    "Cart was not found."));
            if (remove) cart.remove(product, variant, Instant.now());
            else {
                DomainViolation.require(
                        cart.lines().stream().anyMatch(l -> l.matches(product, variant)),
                        DomainViolation.Kind.NOT_FOUND,
                        "Cart item was not found.");
                var item =
                        stock.find(product, variant)
                                .orElseThrow(
                                        () ->
                                                new DomainViolation(
                                                        DomainViolation.Kind.CONFLICT,
                                                        "Insufficient stock."));
                item.assertAvailable(quantity);
                cart.change(product, variant, quantity, item.available(), Instant.now());
            }
            carts.save(cart);
            return;
        }
    }
}
