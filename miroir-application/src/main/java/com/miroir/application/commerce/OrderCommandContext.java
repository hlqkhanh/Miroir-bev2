package com.miroir.application.commerce;

import com.miroir.application.identity.WelcomeOfferPort;
import com.miroir.application.shared.*;
import com.miroir.domain.commerce.model.Order;
import com.miroir.domain.commerce.repository.OrderRepository;
import com.miroir.domain.inventory.*;

import java.time.Instant;
import java.util.function.Consumer;

/** Transaction and ownership boundary shared by the individual order commands. */
public class OrderCommandContext {

    private final OrderRepository orders;

    private final InventoryRepository inventory;

    private final WelcomeOfferPort offers;

    private final OrderAccessPort access;

    public OrderCommandContext(
            OrderRepository orders,
            InventoryRepository inventory,
            WelcomeOfferPort offers,
            OrderAccessPort access) {
        this.orders = orders;
        this.inventory = inventory;
        this.offers = offers;
        this.access = access;
    }

    private Order execute(String id, Consumer<Order> authorize, Consumer<Order> action) {
        return DomainFailures.translate(
                () -> {
                    var order =
                            orders.findById(id)
                                    .orElseThrow(() -> new ApiFailure(404, "Order was not found."));
                    authorize.accept(order);
                    action.accept(order);
                    orders.save(order);
                    if (order.needsStockRestoration()) {
                        for (var line : order.original().lines())
                            inventory.restore(
                                    new StockReservation(
                                            line.productId(),
                                            line.variantId(),
                                            line.quantity(),
                                            ""),
                                    order.restockedAt());
                        if (order.original().welcomeDiscount())
                            offers.restoreForCancelledOrder(order.original().userId(), order.id());
                    }
                    return order;
                });
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Order customer(String id, String user, Consumer<Order> action) {
        return execute(id, o -> o.requireCustomer(user), action);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Order owner(String id, String owner, Consumer<Order> action) {
        return execute(id, o -> o.requireShop(access.shopIdForOwner(owner)), action);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Order expire(String id, Instant now) {
        return execute(id, o -> {}, o -> o.expire(now));
    }
}
