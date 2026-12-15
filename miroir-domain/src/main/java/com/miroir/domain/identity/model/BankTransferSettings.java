package com.miroir.domain.identity.model;

import java.util.List;

public record BankTransferSettings(
        boolean enabled,
        String bankName,
        String accountHolder,
        String accountNumber,
        String qrImageUrl,
        String qrImagePublicId) {
    public BankTransferSettings {
        bankName = bankName == null ? "" : bankName.trim();
        accountHolder = accountHolder == null ? "" : accountHolder.trim();
        accountNumber = accountNumber == null ? "" : accountNumber.trim();
        qrImageUrl = qrImageUrl == null ? "" : qrImageUrl.trim();
        qrImagePublicId = qrImagePublicId == null ? "" : qrImagePublicId.trim();
    }

    public static BankTransferSettings empty() {
        return new BankTransferSettings(false, "", "", "", "", "");
    }

    public BankTransferSettings validated() {
        boolean complete =
                List.of(bankName, accountHolder, accountNumber, qrImageUrl).stream()
                        .allMatch(v -> !v.isBlank());
        return new BankTransferSettings(
                enabled && complete,
                bankName,
                accountHolder,
                accountNumber,
                qrImageUrl,
                qrImagePublicId);
    }
}
