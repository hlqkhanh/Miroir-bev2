package com.miroir.application.identity.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record BankTransferInput(
        Boolean bankTransferEnabled,
        String bankName,
        String accountHolder,
        String accountNumber,
        String qrImageUrl,
        String qrImagePublicId) {
    public static BankTransferInput empty() {
        return new BankTransferInput(null, null, null, null, null, null);
    }
}
