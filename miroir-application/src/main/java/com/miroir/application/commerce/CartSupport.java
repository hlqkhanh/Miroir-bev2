package com.miroir.application.commerce;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.usecase.*;
import com.miroir.application.shared.*;
import com.miroir.domain.commerce.CartPolicy;
import com.miroir.domain.commerce.repository.CartRepository;

import java.util.*;

public class CartSupport {
    public List<OrderItemSnapshot> checkoutItems(CartView.Group group) {
        return reads.checkoutItems(group);
    }

    public List<OrderCostSnapshotPort.Line> costLines(CartView.Group group) {
        return reads.costLines(group);
    }

    private final CartRepository carts;

    private final AddCartItemUseCase addItem;

    private final ChangeCartItemUseCase changeItem;

    public CartSupport(
            CartReadPort reads,
            CartRepository carts,
            com.miroir.application.commerce.usecase.AddCartItemUseCase
                    transactionalAddCartItemUseCase,
            com.miroir.application.commerce.usecase.ChangeCartItemUseCase
                    transactionalChangeCartItemUseCase) {
        this.carts = carts;
        this.addItem = transactionalAddCartItemUseCase;
        this.changeItem = transactionalChangeCartItemUseCase;
        this.reads = reads;
    }

    public Map<String, Object> enrich(
            String userId, List<com.miroir.domain.commerce.model.CartLine> override, boolean cost) {
        return reads.presentation(view(userId, override), cost);
    }

    public List<com.miroir.domain.commerce.model.CartLine> buyNow(
            List<com.miroir.application.commerce.command.BuyNowLineInput> input) {
        require(
                input != null && !input.isEmpty(),
                400,
                "buyNowItems must contain at least one item.");
        var selected = new ArrayList<com.miroir.domain.commerce.model.CartLine>();
        Set<String> seen = new HashSet<>();
        for (var line : input) {
            long count = quantity(line.quantity());
            String product = str(line.productId()).trim(), variant = str(line.variantId()).trim();
            require(
                    !product.isBlank() && !variant.isBlank(),
                    400,
                    "Each buy-now item requires productId and variantId.");
            require(
                    seen.add(product + ":" + variant),
                    400,
                    "Duplicate product variant in buyNowItems.");
            selected.add(new com.miroir.domain.commerce.model.CartLine(product, variant, count));
        }
        return List.copyOf(selected);
    }

    public long quantity(Object value) {
        long q = number(value);
        require(
                q >= 1 && Double.parseDouble(str(value)) == q,
                400,
                "quantity must be a positive integer.");
        return q;
    }

    public Map<String, Object> add(
            String userId, com.miroir.application.commerce.command.CartItemCommand inputCommand) {
        addItem.execute(
                userId,
                str(inputCommand.productId()),
                str(inputCommand.variantId()),
                (inputCommand.quantity() != null) ? quantity(inputCommand.quantity()) : 1);
        return enrich(userId, null, false);
    }

    public long quantity(Double field) {
        long value = number(field);
        require(
                value >= 1 && numberValue(field) == value,
                400,
                "quantity must be a positive integer.");
        return value;
    }

    public Map<String, Object> change(
            String userId, String productId, String variantId, Double field, boolean remove) {
        changeItem.execute(userId, productId, variantId, remove ? 0 : quantity(field), remove);
        return enrich(userId, null, false);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> selectAddress(String userId, String address) {
        return selectAddress(userId, (Object) address);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> selectAddress(String userId, Object addressId) {
        require(
                addressId == null || reads.ownsAddress(userId, str(addressId)),
                404,
                "Address was not found.");
        {
            var cart =
                    carts.findByUserId(userId)
                            .orElseGet(
                                    () ->
                                            com.miroir.domain.commerce.model.Cart.empty(
                                                    userId, java.time.Instant.now()));
            cart.selectAddress(addressId == null ? null : str(addressId), java.time.Instant.now());
            carts.save(cart);
        }
        return enrich(userId, null, false);
    }

    public Map<String, Object> change(
            String userId, String productId, String variantId, Object value, boolean remove) {
        changeItem.execute(userId, productId, variantId, remove ? 0 : quantity(value), remove);
        return enrich(userId, null, false);
    }

    private final CartReadPort reads;

    public CartView view(String userId, List<com.miroir.domain.commerce.model.CartLine> override) {
        var snapshot = reads.load(userId, override);
        var productIndex = new HashMap<String, CartReadPort.Product>();
        snapshot.products().forEach(product -> productIndex.put(product.id(), product));
        var shopIndex = new HashMap<String, CartReadPort.Shop>();
        snapshot.shops().forEach(shop -> shopIndex.put(shop.id(), shop));
        // This Map is an index by shop ID, not an untyped business document.
        var groups = new LinkedHashMap<String, List<CartView.Item>>();
        var groupShops = new HashMap<String, CartReadPort.Shop>();
        for (var line : snapshot.cart().items()) {
            var product = productIndex.get(line.productId());
            var variant =
                    product == null
                            ? null
                            : product.variants().stream()
                                    .filter(value -> Objects.equals(value.id(), line.variantId()))
                                    .findFirst()
                                    .orElse(null);
            var shop = product == null ? null : shopIndex.get(product.shopId());
            var assessment =
                    CartPolicy.assess(
                            product == null
                                    ? null
                                    : new CartPolicy.Product(
                                            product.shopId(),
                                            product.status(),
                                            product.availability(),
                                            product.unitPrice()),
                            variant == null
                                    ? null
                                    : new CartPolicy.Variant(variant.active(), variant.stock()),
                            shop == null ? null : new CartPolicy.Shop(shop.id(), shop.status()),
                            line.quantity(),
                            snapshot.eligibleShopIds());
            String groupId = product == null ? "unavailable" : product.shopId();
            groups.computeIfAbsent(groupId, ignored -> new ArrayList<>())
                    .add(new CartView.Item(line, product, variant, assessment));
            if (shop != null) groupShops.put(groupId, shop);
        }
        var priced =
                groups.values().stream()
                        .flatMap(List::stream)
                        .map(
                                item ->
                                        new com.miroir.domain.commerce.model.CartPricing.Line(
                                                item.productId(),
                                                item.variantId(),
                                                item.shopId() == null ? "" : item.shopId(),
                                                item.product() == null ? "" : item.product().name(),
                                                new com.miroir.domain.shared.Money(
                                                        item.product() == null
                                                                ? 0
                                                                : item.product().unitPrice()),
                                                item.quantity(),
                                                item.available()))
                        .toList();
        var discount =
                com.miroir.domain.commerce.model.CartPricing.welcomeDiscount(
                                priced, snapshot.welcomeAvailable())
                        .orElse(null);
        var result = new ArrayList<CartView.Group>();
        long subtotal = 0, total = 0;
        for (var entry : groups.entrySet()) {
            var shop = groupShops.get(entry.getKey());
            long groupSubtotal =
                    entry.getValue().stream().mapToLong(CartView.Item::lineTotal).sum();
            long amount =
                    discount != null && shop != null && Objects.equals(discount.shopId(), shop.id())
                            ? discount.amount().amount()
                            : 0;
            result.add(
                    new CartView.Group(
                            shop,
                            List.copyOf(entry.getValue()),
                            groupSubtotal,
                            amount,
                            groupSubtotal - amount));
            subtotal += groupSubtotal;
            total += groupSubtotal - amount;
        }
        return new CartView(
                snapshot.cart(),
                List.copyOf(result),
                snapshot.cart().items().stream().mapToLong(CartReadPort.Line::quantity).sum(),
                subtotal,
                discount,
                discount == null ? 0 : discount.amount().amount(),
                total);
    }
}
