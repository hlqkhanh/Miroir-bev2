package com.miroir.application.commerce.usecase;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.*;
import com.miroir.application.commerce.command.CheckoutCommand;
import com.miroir.application.notification.*;
import com.miroir.application.shared.*;
import com.miroir.application.shipping.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class CheckoutUseCase {

    private final PlaceOrderUseCase placeOrder;

    private final com.miroir.domain.commerce.repository.CheckoutBatchRepository batches;

    private final CheckoutQueries queries;

    private final OrderCostSnapshotPort costSnapshots;

    private final com.miroir.application.identity.WelcomeOfferPort offers;

    private final com.miroir.domain.inventory.InventoryRepository stock;

    private final com.miroir.domain.commerce.repository.CartRepository cartRepository;

    private final CartSupport carts;

    private final AddressSupport addresses;

    private final ShippingPort shipping;

    private final NotificationSupport notifications;

    public CheckoutUseCase(
            CartSupport carts,
            AddressSupport addresses,
            ShippingPort shipping,
            NotificationSupport notifications,
            com.miroir.domain.inventory.InventoryRepository stock,
            com.miroir.domain.commerce.repository.CartRepository cartRepository,
            com.miroir.application.commerce.OrderCreationPort orderCreation,
            com.miroir.domain.commerce.repository.CheckoutBatchRepository batches,
            CheckoutQueries queries,
            OrderCostSnapshotPort costSnapshots,
            com.miroir.application.identity.WelcomeOfferPort offers) {
        this.batches = batches;
        this.queries = queries;
        this.costSnapshots = costSnapshots;
        this.offers = offers;
        this.stock = stock;
        this.cartRepository = cartRepository;
        this.placeOrder = new PlaceOrderUseCase(orderCreation);
        this.carts = carts;
        this.addresses = addresses;
        this.shipping = shipping;
        this.notifications = notifications;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public List<Map<String, Object>> execute(CheckoutCommand command) {
        return DomainFailures.translate(() -> checkout(command));
    }

    private List<Map<String, Object>> checkout(CheckoutCommand command) {
        String userId = command.userId();
        String key = command.idempotencyKey().trim();
        require(!key.isBlank(), 400, "idempotencyKey is required.");
        var buyNow = command.buyNowLines();
        var existing = queries.completed(userId, key, true);
        if (!existing.isEmpty()) return existing;
        var duplicate = queries.completed(userId, key, false);
        if (!duplicate.isEmpty()) return duplicate;
        batches.claim(userId, key, Instant.now());
        var cart = carts.view(userId, buyNow);
        require(cart.itemCount() > 0, 409, "Cart is empty.");
        require(
                cart.groups().stream()
                        .flatMap(group -> group.items().stream())
                        .allMatch(CartView.Item::available),
                409,
                "Cart contains unavailable items. No order was created.");
        var recipient = addresses.recipient(userId, command, cart.source().addressId());
        Instant now = Instant.now();
        List<Map<String, Object>> created = new ArrayList<>();
        for (var group : cart.groups()) {
            var shop = queries.shop(group.shop().id());
            var billing = queries.owner(shop.ownerId());
            String payment = command.paymentFor(shop.id());
            require(
                    Set.of("cash", "bank_transfer").contains(payment),
                    400,
                    "Invalid payment method for shop " + shop.name() + ".");
            if ("bank_transfer".equals(payment))
                require(
                        shop.bankAccount().available(),
                        409,
                        shop.name() + " has not configured bank transfer.");
            for (var item : group.items())
                stock.reserve(
                        new com.miroir.domain.inventory.StockReservation(
                                item.productId(),
                                item.variantId(),
                                item.quantity(),
                                str(item.product().name())),
                        now);
            var rate =
                    shipping.checkout(
                            shop.id(), group.total(), recipient, command.shippingFor(shop.id()));
            String orderCode;
            int attempts = 0;
            do {
                String suffix = id().replace("-", "").substring(0, 4).toUpperCase(Locale.ROOT);
                orderCode =
                        "MIR"
                                + DateTimeFormatter.ofPattern("yyMMddHHmmssSSS")
                                        .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                                        .format(Instant.now())
                                + suffix;
                require(++attempts <= 5, 503, "Could not generate a unique order code.");
            } while (queries.orderCodeExists(orderCode));
            var items = carts.checkoutItems(group);
            var discount = cart.discount();
            if (discount != null && !Objects.equals(discount.shopId(), shop.id())) discount = null;
            long amount = discount == null ? 0 : discount.amount().amount();
            String orderId = id();
            if (discount != null) offers.claim(userId, orderId, now);
            var draft =
                    new com.miroir.domain.commerce.model.OrderDraft(
                            orderId,
                            userId,
                            shop.id(),
                            orderCode,
                            payment,
                            items.stream()
                                    .map(
                                            item ->
                                                    new com.miroir.domain.commerce.model
                                                            .PricedOrderLine(
                                                            item.productId(),
                                                            item.variantId(),
                                                            item.quantity(),
                                                            new com.miroir.domain.shared.Money(
                                                                    item.unitPrice() == null
                                                                            ? 0
                                                                            : item.unitPrice()
                                                                                    .longValue())))
                                    .toList(),
                            new com.miroir.domain.shared.Money(amount),
                            new com.miroir.domain.shared.Money(rate.fee()));
            var snapshot =
                    new OrderPlacementSnapshot(
                            key, shop, billing, recipient, items, rate, discount, now);
            var order = placeOrder.execute(draft, now, snapshot);
            costSnapshots.save(orderId, shop.id(), carts.costLines(group), now);
            notifications.create(
                    "shop",
                    shop.ownerId(),
                    "order_created",
                    "Đơn hàng mới",
                    orderCode + " vừa được tạo.",
                    orderId,
                    null);
            created.add(order);
        }
        if (buyNow == null)
            cartRepository
                    .findByUserId(userId)
                    .ifPresent(
                            saved -> {
                                saved.clear(now);
                                cartRepository.save(saved);
                            });
        return created;
    }
}
