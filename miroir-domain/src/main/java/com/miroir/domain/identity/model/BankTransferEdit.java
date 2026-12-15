package com.miroir.domain.identity.model;

public record BankTransferEdit(
        boolean enabled,
        String bankName,
        String accountHolder,
        String accountNumber,
        String qrImageUrl,
        String qrImagePublicId) {
    public BankTransferSettings apply(BankTransferSettings old) {
        return new BankTransferSettings(
                enabled,
                bankName == null ? old.bankName() : bankName,
                accountHolder == null ? old.accountHolder() : accountHolder,
                accountNumber == null ? old.accountNumber() : accountNumber,
                qrImageUrl == null ? old.qrImageUrl() : qrImageUrl,
                qrImagePublicId == null ? old.qrImagePublicId() : qrImagePublicId);
    }
}
