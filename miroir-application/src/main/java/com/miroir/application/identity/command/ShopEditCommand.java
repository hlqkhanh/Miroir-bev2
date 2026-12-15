package com.miroir.application.identity.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ShopEditCommand(
        String name,
        String slug,
        String status,
        String ownerId,
        String description,
        String logoUrl,
        String coverUrl,
        ContactInput contact,
        BankTransferInput paymentSettings) {
    public static ShopEditCommand forStatus(String status) {
        return new ShopEditCommand(null, null, status, null, null, null, null, null, null);
    }

    public static ShopEditCommand forPaymentSettings(BankTransferInput settings) {
        return new ShopEditCommand(null, null, null, null, null, null, null, null, settings);
    }
}
