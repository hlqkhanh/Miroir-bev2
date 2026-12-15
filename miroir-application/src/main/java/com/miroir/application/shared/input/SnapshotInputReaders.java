package com.miroir.application.shared.input;

import java.util.*;
import java.util.function.Function;

/** One-way readers for stored snapshots/import fixtures. HTTP DTO mappers never call these readers. */
public final class SnapshotInputReaders {
    private SnapshotInputReaders() {}

    public static com.miroir.application.billing.command.PaymentWebhookCommand
            readPaymentWebhookCommand(Map<String, Object> input) {
        var extras = new LinkedHashMap<String, Object>(input);
        extras.keySet().removeAll(Set.of("code", "desc", "success", "signature", "data"));
        return new com.miroir.application.billing.command.PaymentWebhookCommand(
                read(input, "code", com.miroir.domain.shared.Values::str),
                        read(input, "desc", com.miroir.domain.shared.Values::str),
                read(input, "success", Boolean.TRUE::equals),
                        read(input, "signature", com.miroir.domain.shared.Values::str),
                com.miroir.domain.shared.Values.obj(input.get("data")), extras);
    }

    public static List<com.miroir.application.returns.command.ReturnLineInput> readReturnItems(
            Object value) {
        return com.miroir.domain.shared.Values.docs(value).stream()
                .map(SnapshotInputReaders::readReturnLineInput)
                .toList();
    }

    private static <T> T read(
            Map<String, Object> input, String field, Function<Object, T> convert) {
        return input.get(field) == null ? null : convert.apply(input.get(field));
    }

    public static com.miroir.application.billing.command.PaymentCreationCommand
            readPaymentCreationCommand(Map<String, Object> input) {
        return new com.miroir.application.billing.command.PaymentCreationCommand(
                read(input, "planCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "invoiceId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.billing.command.PlanEditCommand readPlanEditCommand(
            Map<String, Object> input) {
        return new com.miroir.application.billing.command.PlanEditCommand(
                read(input, "amount", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "trialEnabled", v -> Boolean.TRUE.equals(v)),
                read(input, "name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "features", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)));
    }

    public static com.miroir.application.catalog.command.AiUpdateCommand readAiUpdateCommand(
            Map<String, Object> input) {
        return new com.miroir.application.catalog.command.AiUpdateCommand(
                read(input, "productIds", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)));
    }

    public static com.miroir.application.catalog.command.ProductEditCommand readProductEditCommand(
            Map<String, Object> input) {
        return new com.miroir.application.catalog.command.ProductEditCommand(
                read(input, "id", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "shopId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "category", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "description", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "gender", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "availability", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitCategory", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitIntent", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "imageUrl", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "imagePublicId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "colors", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "sizes", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "styleTags", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(
                        input,
                        "occasionTags",
                        v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "price", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "status", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "variants",
                        v ->
                                com.miroir.domain.shared.Values.docs(v).stream()
                                        .map(SnapshotInputReaders::readVariantInput)
                                        .toList()));
    }

    public static com.miroir.application.catalog.command.ProductReviewCommand
            readProductReviewCommand(Map<String, Object> input) {
        return new com.miroir.application.catalog.command.ProductReviewCommand(
                read(input, "rating", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "comment", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitFeedback", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "context", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.catalog.command.VariantInput readVariantInput(
            Map<String, Object> input) {
        return new com.miroir.application.catalog.command.VariantInput(
                read(input, "id", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "sku", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "color", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "size", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "stockQuantity",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "active", v -> Boolean.TRUE.equals(v)),
                read(
                        input,
                        "costPrice",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "fitMeasurements",
                        v -> readMeasurementsInput(com.miroir.domain.shared.Values.obj(v))));
    }

    public static com.miroir.application.catalog.query.CatalogFilterQuery readCatalogFilterQuery(
            Map<String, Object> input) {
        return new com.miroir.application.catalog.query.CatalogFilterQuery(
                read(input, "shopId", com.miroir.domain.shared.Values::str),
                read(input, "category", com.miroir.domain.shared.Values::str),
                read(input, "gender", com.miroir.domain.shared.Values::str),
                read(input, "minPrice", com.miroir.domain.shared.Values::str),
                read(input, "maxPrice", com.miroir.domain.shared.Values::str),
                read(input, "search", com.miroir.domain.shared.Values::str),
                read(input, "page", com.miroir.domain.shared.Values::str),
                read(input, "limit", com.miroir.domain.shared.Values::str),
                read(input, "status", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.commerce.command.BuyNowLineInput readBuyNowLineInput(
            Map<String, Object> input) {
        return new com.miroir.application.commerce.command.BuyNowLineInput(
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "variantId", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "quantity",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.commerce.command.BuyNowPreviewCommand
            readBuyNowPreviewCommand(Map<String, Object> input) {
        return new com.miroir.application.commerce.command.BuyNowPreviewCommand(
                read(
                        input,
                        "items",
                        v ->
                                com.miroir.domain.shared.Values.docs(v).stream()
                                        .map(SnapshotInputReaders::readBuyNowLineInput)
                                        .toList()));
    }

    public static com.miroir.application.commerce.command.CartAddressCommand readCartAddressCommand(
            Map<String, Object> input) {
        return new com.miroir.application.commerce.command.CartAddressCommand(
                read(input, "addressId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.commerce.command.CartItemCommand readCartItemCommand(
            Map<String, Object> input) {
        return new com.miroir.application.commerce.command.CartItemCommand(
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "variantId", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "quantity",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.commerce.command.OrderActionCommand readOrderActionCommand(
            Map<String, Object> input) {
        return new com.miroir.application.commerce.command.OrderActionCommand(
                read(input, "status", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "action", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "reason", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "approved", v -> Boolean.TRUE.equals(v)),
                read(input, "instructions", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "message", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.commerce.command.ShippingRatesCommand
            readShippingRatesCommand(Map<String, Object> input) {
        return new com.miroir.application.commerce.command.ShippingRatesCommand(
                read(input, "shopId", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "deliveryAddress",
                        v -> readAddressEditCommand(com.miroir.domain.shared.Values.obj(v))),
                read(
                        input,
                        "itemsValue",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "itemsWeight",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.commerce.query.OrderFilterQuery readOrderFilterQuery(
            Map<String, Object> input) {
        return new com.miroir.application.commerce.query.OrderFilterQuery(
                read(input, "status", com.miroir.domain.shared.Values::str),
                read(input, "paymentStatus", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.conversation.command.OpenConversationCommand
            readOpenConversationCommand(Map<String, Object> input) {
        return new com.miroir.application.conversation.command.OpenConversationCommand(
                read(input, "shopId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "userId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "orderId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "contextType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "contextId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.conversation.command.SendMessageCommand
            readSendMessageCommand(Map<String, Object> input) {
        return new com.miroir.application.conversation.command.SendMessageCommand(
                read(input, "text", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "clientMessageId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "contextType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "contextId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.conversation.query.ConversationPageQuery
            readConversationPageQuery(Map<String, Object> input) {
        return new com.miroir.application.conversation.query.ConversationPageQuery(
                read(input, "limit", com.miroir.domain.shared.Values::str),
                read(input, "cursor", com.miroir.domain.shared.Values::str),
                read(input, "before", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.identity.command.BankTransferInput readBankTransferInput(
            Map<String, Object> input) {
        return new com.miroir.application.identity.command.BankTransferInput(
                read(input, "bankTransferEnabled", v -> Boolean.TRUE.equals(v)),
                read(input, "bankName", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "accountHolder", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "accountNumber", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "qrImageUrl", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "qrImagePublicId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.ContactInput readContactInput(
            Map<String, Object> input) {
        return new com.miroir.application.identity.command.ContactInput(
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "phone", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "address", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "website", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "facebook", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "instagram", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.LoginCommand readLoginCommand(
            Map<String, Object> input) {
        return new com.miroir.application.identity.command.LoginCommand(
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "password", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.OwnerDeletionCommand
            readOwnerDeletionCommand(Map<String, Object> input) {
        return new com.miroir.application.identity.command.OwnerDeletionCommand(
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "password", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "confirmation", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.PasswordResetCommand
            readPasswordResetCommand(Map<String, Object> input) {
        return new com.miroir.application.identity.command.PasswordResetCommand(
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "accountType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "otp", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "newPassword", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.ProfileCommand readProfileCommand(
            Map<String, Object> input) {
        return new com.miroir.application.identity.command.ProfileCommand(
                read(input, "gender", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "bodyShape", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "skinTone", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "modelImageUrl", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "modelImagePublicId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitPreference", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "stylePreferences",
                        v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "height", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "weight", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "bust", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "waist", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "hips", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "shoulder",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "measurements",
                        v -> readMeasurementsInput(com.miroir.domain.shared.Values.obj(v))),
                read(input, "fitConsent", v -> Boolean.TRUE.equals(v)));
    }

    public static com.miroir.application.identity.command.RegistrationCommand
            readRegistrationCommand(Map<String, Object> input) {
        return new com.miroir.application.identity.command.RegistrationCommand(
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "password", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.identity.command.ShopEditCommand readShopEditCommand(
            Map<String, Object> input) {
        return new com.miroir.application.identity.command.ShopEditCommand(
                read(input, "name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "slug", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "status", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "ownerId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "description", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "logoUrl", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "coverUrl", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "contact",
                        v -> readContactInput(com.miroir.domain.shared.Values.obj(v))),
                read(
                        input,
                        "paymentSettings",
                        v -> readBankTransferInput(com.miroir.domain.shared.Values.obj(v))));
    }

    public static com.miroir.application.reporting.command.ActivitySimulationCommand
            readActivitySimulationCommand(Map<String, Object> input) {
        return new com.miroir.application.reporting.command.ActivitySimulationCommand(
                read(
                        input,
                        "targetMau",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "targetViews",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.reporting.command.CustomerDeletionCommand
            readCustomerDeletionCommand(Map<String, Object> input) {
        return new com.miroir.application.reporting.command.CustomerDeletionCommand(
                read(input, "ids", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "id", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "emails", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "email", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.reporting.command.ShopEventCommand readShopEventCommand(
            Map<String, Object> input) {
        return new com.miroir.application.reporting.command.ShopEventCommand(
                read(input, "shopId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "userId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "eventType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "sessionId", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "metadata",
                        v ->
                                Collections.unmodifiableMap(
                                        new LinkedHashMap<>(
                                                com.miroir.domain.shared.Values.obj(v)))));
    }

    public static com.miroir.application.reporting.query.ActivityTargetsQuery
            readActivityTargetsQuery(Map<String, Object> input) {
        return new com.miroir.application.reporting.query.ActivityTargetsQuery(
                read(input, "targetMau", com.miroir.domain.shared.Values::str),
                read(input, "targetViews", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.reporting.query.AdminFilterQuery readAdminFilterQuery(
            Map<String, Object> input) {
        return new com.miroir.application.reporting.query.AdminFilterQuery(
                read(input, "status", com.miroir.domain.shared.Values::str),
                read(input, "search", com.miroir.domain.shared.Values::str),
                read(input, "category", com.miroir.domain.shared.Values::str),
                read(input, "shopId", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.reporting.query.CustomerReportQuery
            readCustomerReportQuery(Map<String, Object> input) {
        return new com.miroir.application.reporting.query.CustomerReportQuery(
                read(input, "range", com.miroir.domain.shared.Values::str),
                read(input, "month", com.miroir.domain.shared.Values::str),
                read(input, "page", com.miroir.domain.shared.Values::str),
                read(input, "search", com.miroir.domain.shared.Values::str),
                read(input, "status", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.reporting.query.RevenuePeriodQuery readRevenuePeriodQuery(
            Map<String, Object> input) {
        return new com.miroir.application.reporting.query.RevenuePeriodQuery(
                read(input, "from", com.miroir.domain.shared.Values::str),
                read(input, "to", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.returns.command.DisputeEditCommand readDisputeEditCommand(
            Map<String, Object> input) {
        return new com.miroir.application.returns.command.DisputeEditCommand(
                read(input, "message", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "status", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "resolution", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.returns.command.ReturnActionCommand
            readReturnActionCommand(Map<String, Object> input) {
        return new com.miroir.application.returns.command.ReturnActionCommand(
                read(input, "message", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "approved", v -> Boolean.TRUE.equals(v)),
                read(input, "reason", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "instructions", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.returns.command.ReturnFormCommand readReturnFormCommand(
            Map<String, Object> input) {
        return new com.miroir.application.returns.command.ReturnFormCommand(
                read(input, "items", com.miroir.domain.shared.Values::str),
                read(input, "reason", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "reasonCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "bankName", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "accountNumber", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "accountHolder", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "trackingCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "note", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.returns.command.ReturnLineInput readReturnLineInput(
            Map<String, Object> input) {
        return new com.miroir.application.returns.command.ReturnLineInput(
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "variantId", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "quantity",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.returns.query.CaseFilterQuery readCaseFilterQuery(
            Map<String, Object> input) {
        return new com.miroir.application.returns.query.CaseFilterQuery(
                read(input, "status", com.miroir.domain.shared.Values::str),
                read(input, "search", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.shared.command.MeasurementsInput readMeasurementsInput(
            Map<String, Object> input) {
        return new com.miroir.application.shared.command.MeasurementsInput(
                read(input, "height", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "weight", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "bust", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "waist", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "hips", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "shoulder",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "chest", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "length", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "sleeveLength",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "inseam", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "outseam",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.shipping.command.AddressEditCommand readAddressEditCommand(
            Map<String, Object> input) {
        return new com.miroir.application.shipping.command.AddressEditCommand(
                read(input, "recipientName", com.miroir.domain.shared.Values::str),
                read(input, "name", com.miroir.domain.shared.Values::str),
                read(input, "phone", com.miroir.domain.shared.Values::str),
                read(input, "label", com.miroir.domain.shared.Values::str),
                read(input, "addressLine", com.miroir.domain.shared.Values::str),
                read(input, "provinceCode", com.miroir.domain.shared.Values::str),
                read(input, "provinceName", com.miroir.domain.shared.Values::str),
                read(input, "districtCode", com.miroir.domain.shared.Values::str),
                read(input, "districtName", com.miroir.domain.shared.Values::str),
                read(input, "wardCode", com.miroir.domain.shared.Values::str),
                read(input, "wardName", com.miroir.domain.shared.Values::str),
                read(input, "addressVersion", com.miroir.domain.shared.Values::str),
                read(input, "carrierLegacyWardCode", com.miroir.domain.shared.Values::str),
                read(input, "note", com.miroir.domain.shared.Values::str),
                read(input, "isDefault", Boolean.TRUE::equals),
                read(input, "setAsDefault", Boolean.TRUE::equals),
                read(input, "province", com.miroir.domain.shared.Values::str),
                read(input, "district", com.miroir.domain.shared.Values::str),
                read(input, "ward", com.miroir.domain.shared.Values::str),
                read(input, "address_detail", com.miroir.domain.shared.Values::str));
    }

    public static com.miroir.application.shipping.command.CredentialsInput readCredentialsInput(
            Map<String, Object> input) {
        return new com.miroir.application.shipping.command.CredentialsInput(
                read(input, "client_id", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "api_token", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.shipping.command.PickupAddressInput readPickupAddressInput(
            Map<String, Object> input) {
        return new com.miroir.application.shipping.command.PickupAddressInput(
                read(input, "addressVersion", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "provinceCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "districtCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "wardCode", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "province_code", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "district_code", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "ward_code", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "province_name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "district_name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "ward_name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "address_detail", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "phone", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "contact_name", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "carrierLegacyWardCode", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.shipping.command.ShippingConfigurationCommand
            readShippingConfigurationCommand(Map<String, Object> input) {
        return new com.miroir.application.shipping.command.ShippingConfigurationCommand(
                read(input, "is_active", v -> Boolean.TRUE.equals(v)),
                read(input, "environment", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "shop_code", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "pickup_address",
                        v -> readPickupAddressInput(com.miroir.domain.shared.Values.obj(v))),
                read(
                        input,
                        "credentials",
                        v -> readCredentialsInput(com.miroir.domain.shared.Values.obj(v))));
    }

    public static com.miroir.application.styling.command.BudgetInput readBudgetInput(
            Map<String, Object> input) {
        return new com.miroir.application.styling.command.BudgetInput(
                read(input, "min", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "max", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "total", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.styling.command.FashionFeedbackCommand
            readFashionFeedbackCommand(Map<String, Object> input) {
        return new com.miroir.application.styling.command.FashionFeedbackCommand(
                read(input, "eventType", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "userId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "productIds", v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "reason", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "outfitId", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.styling.command.FitEventCommand readFitEventCommand(
            Map<String, Object> input) {
        return new com.miroir.application.styling.command.FitEventCommand(
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "shopId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "variantId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "type", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "dataStatus", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "confidence", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.styling.command.FitFeedbackCommand readFitFeedbackCommand(
            Map<String, Object> input) {
        return new com.miroir.application.styling.command.FitFeedbackCommand(
                read(input, "variantId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "outcome", v -> com.miroir.domain.shared.Values.str(v)));
    }

    public static com.miroir.application.styling.command.FitRecommendationCommand
            readFitRecommendationCommand(Map<String, Object> input) {
        return new com.miroir.application.styling.command.FitRecommendationCommand(
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "fitPreference", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "profileOverride",
                        v -> readStyleProfileInput(com.miroir.domain.shared.Values.obj(v))));
    }

    public static com.miroir.application.styling.command.OutfitRecommendationCommand
            readOutfitRecommendationCommand(Map<String, Object> input) {
        return new com.miroir.application.styling.command.OutfitRecommendationCommand(
                read(input, "prompt", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "gender", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "desiredOutfitCount",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "occasion", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "bodyShape", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "skinTone", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "feedback", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "stylePreferences",
                        v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "budget", v -> readBudgetInput(com.miroir.domain.shared.Values.obj(v))),
                read(
                        input,
                        "profile",
                        v -> readStyleProfileInput(com.miroir.domain.shared.Values.obj(v))),
                read(
                        input,
                        "measurements",
                        v -> readMeasurementsInput(com.miroir.domain.shared.Values.obj(v))));
    }

    public static com.miroir.application.styling.command.StyleProfileInput readStyleProfileInput(
            Map<String, Object> input) {
        return new com.miroir.application.styling.command.StyleProfileInput(
                read(input, "gender", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "bodyShape", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "skinTone", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "occasion", v -> com.miroir.domain.shared.Values.str(v)),
                read(input, "feedback", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "stylePreferences",
                        v -> com.miroir.domain.catalog.ProductPolicy.strings(v)),
                read(input, "fitPreference", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "measurements",
                        v -> readMeasurementsInput(com.miroir.domain.shared.Values.obj(v))),
                read(input, "height", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "weight", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "bust", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "waist", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "hips", v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(
                        input,
                        "shoulder",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)));
    }

    public static com.miroir.application.styling.command.TryOnCommand readTryOnCommand(
            Map<String, Object> input) {
        return new com.miroir.application.styling.command.TryOnCommand(
                read(input, "tryOnType", v -> com.miroir.domain.shared.Values.str(v)),
                read(
                        input,
                        "batchSize",
                        v -> com.miroir.domain.catalog.ProductPolicy.numberValue(v)),
                read(input, "productId", v -> com.miroir.domain.shared.Values.str(v)));
    }
}
