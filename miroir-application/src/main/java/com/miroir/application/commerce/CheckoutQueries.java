package com.miroir.application.commerce;

import java.util.*;

/** Read projections crossing catalog/identity boundaries; never exposes write access. */
public interface CheckoutQueries {
    record Shop(String id, String ownerId, String name, String logoUrl, BankAccount bankAccount) {}

    record BankAccount(
            boolean enabled,
            String bankName,
            String accountHolder,
            String accountNumber,
            String qrImageUrl,
            String qrImagePublicId,
            Set<BankField> storedFields) {
        public BankAccount {
            storedFields = Set.copyOf(storedFields);
        }

        public boolean available() {
            return enabled
                    && present(bankName)
                    && present(accountHolder)
                    && present(accountNumber)
                    && present(qrImageUrl);
        }

        private static boolean present(String value) {
            return value != null && !value.isBlank();
        }
    }

    enum BankField {
        BANK_NAME("bankName"),
        ACCOUNT_HOLDER("accountHolder"),
        ACCOUNT_NUMBER("accountNumber"),
        QR_IMAGE_URL("qrImageUrl"),
        QR_IMAGE_PUBLIC_ID("qrImagePublicId");
        private final String key;

        BankField(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    record OwnerBilling(
            String cycleId, String planCode, Number commissionRate, boolean rateDefined) {
        public Number effectiveCommissionRate() {
            if (rateDefined) return commissionRate;
            return "STARTER_A".equals(planCode) ? 0.025 : 0.0;
        }
    }

    List<Map<String, Object>> completed(String userId, String key, boolean chronological);

    Shop shop(String shopId);

    OwnerBilling owner(String ownerId);

    boolean orderCodeExists(String code);
}
