package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.util.*;

public record CustomerBatchDeletion(List<String> ids, List<String> emails) {
    public record Customer(
            String id, String name, String email, boolean hasName, boolean hasEmail) {}

    public CustomerBatchDeletion {
        ids = List.copyOf(ids);
        emails = List.copyOf(emails);
        require(
                !ids.isEmpty() || !emails.isEmpty(),
                Kind.INVALID_INPUT,
                "Cần cung cấp id hoặc email của customer để xóa.");
    }

    public static void requireMatches(List<Customer> matches) {
        require(!matches.isEmpty(), Kind.NOT_FOUND, "Không tìm thấy customer phù hợp để xóa.");
    }
}
