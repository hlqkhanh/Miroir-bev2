package com.miroir.domain.billing;

import static com.miroir.domain.shared.Values.*;

import java.time.*;
import java.util.*;

public final class SubscriptionPolicy {
    private SubscriptionPolicy() {}

    public static String normalize(Object code) {
        String c = str(code);
        return Set.of("PRO_INSIGHT", "SHOP_OWNER_MONTHLY").contains(c) ? "GROWTH" : c;
    }

    public static boolean active(Map<String, Object> subscription) {
        Object expiry = subscription.get("expiresAt");
        Instant end;
        try {
            end = expiry instanceof Date d ? d.toInstant() : Instant.parse(str(expiry));
        } catch (Exception e) {
            return false;
        }
        return "active".equals(subscription.get("status"))
                && !str(subscription.get("planCode")).isBlank()
                && !"FREE".equals(subscription.get("planCode"))
                && end.isAfter(Instant.now());
    }

    public static List<String> features(String code) {
        return switch (normalize(code)) {
            case "STARTER_A" -> List.of("Dashboard cơ bản", "30 lượt Try-On", "Hoa hồng 2,5%");
            case "STARTER_B" -> List.of("Dashboard cơ bản", "30 lượt Try-On", "Không hoa hồng");
            case "GROWTH" ->
                    List.of(
                            "Dashboard nâng cao",
                            "60 lượt Try-On",
                            "Gợi ý kinh doanh AI",
                            "Gợi ý phối đồ B2C",
                            "Insight Style & Budget",
                            "Báo cáo tư vấn AI mỗi kỳ");
            default -> List.of();
        };
    }

    public static Map<String, Object> summary(String type, Map<String, Object> s) {
        if ("user".equals(type))
            return m(
                    "planCode",
                    "FREE",
                    "status",
                    "free",
                    "expiresAt",
                    null,
                    "isPremium",
                    false,
                    "allFeaturesIncluded",
                    true,
                    "features",
                    List.of(),
                    "usage",
                    null);
        boolean valid = active(s) && s.get("suspendedAt") == null;
        String code = normalize(s.get("planCode"));
        boolean growth = "GROWTH".equals(code);
        String name =
                switch (code) {
                    case "STARTER_A" -> "Starter A";
                    case "STARTER_B" -> "Starter B";
                    case "GROWTH" -> "Growth";
                    default -> "";
                };
        return m(
                "planCode",
                valid ? code : "FREE",
                "previousPlanCode",
                code.isBlank() ? null : code,
                "status",
                s.get("suspendedAt") != null ? "suspended" : valid ? "active" : "inactive",
                "startsAt",
                s.get("startsAt"),
                "expiresAt",
                s.get("expiresAt"),
                "cycleId",
                s.get("cycleId"),
                "isPremium",
                valid,
                "grantType",
                valid ? s.get("grantType") : null,
                "tier",
                valid ? (growth ? "growth" : "basic") : null,
                "planName",
                Set.of("PRO_INSIGHT", "SHOP_OWNER_MONTHLY").contains(str(s.get("planCode")))
                        ? name
                        : s.getOrDefault("planName", name.isBlank() ? null : name),
                "features",
                valid ? s.getOrDefault("features", features(code)) : List.of(),
                "tryOnQuota",
                s.getOrDefault("tryOnQuota", growth ? 60 : name.isBlank() ? 0 : 30),
                "overagePrice",
                s.getOrDefault("overagePrice", growth ? 2500 : name.isBlank() ? 0 : 3000),
                "commissionRate",
                s.getOrDefault("commissionRate", "STARTER_A".equals(code) ? 0.025 : 0),
                "creditBalance",
                s.getOrDefault("creditBalance", 0),
                "usage",
                null,
                "pendingRenewal",
                s.get("pendingRenewal") == null
                        ? null
                        : m("planCode", at(obj(s.get("pendingRenewal")), "planSnapshot.code")));
    }
}
