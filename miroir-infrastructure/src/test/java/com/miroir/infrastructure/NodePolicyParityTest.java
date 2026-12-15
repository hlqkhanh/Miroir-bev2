package com.miroir.infrastructure;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.miroir.domain.reporting.ShopAnalyticsPolicy;
import com.miroir.domain.styling.*;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

class NodePolicyParityTest {
    private static Map<String, Object> fixture;

    @BeforeAll
    static void load() throws Exception {
        try (var stream =
                NodePolicyParityTest.class.getResourceAsStream("/node-policy-parity.json")) {
            assertNotNull(stream);
            fixture =
                    new JacksonJsonAdapter()
                            .decode(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Object canonical(Object v) {
        if (v instanceof Number n) return BigDecimal.valueOf(n.doubleValue()).stripTrailingZeros();
        if (v instanceof Date d)
            return d.toInstant()
                    .toString()
                    .replace("Z", d.toInstant().toString().contains(".") ? "Z" : ".000Z");
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new TreeMap<>();
            m.forEach((k, value) -> out.put(str(k), canonical(value)));
            return out;
        }
        if (v instanceof List<?> l) return l.stream().map(NodePolicyParityTest::canonical).toList();
        return v;
    }

    private static void same(Object expected, Object actual) {
        assertEquals(canonical(expected), canonical(actual));
    }

    private static Date date(Object value) {
        return Date.from(Instant.parse(str(value)));
    }

    private static List<Map<String, Object>> rows(Map<String, Object> input, String key) {
        var rows = new ArrayList<>(docs(input.get(key)));
        for (var row : rows)
            if (row.get("createdAt") instanceof String s) row.put("createdAt", date(s));
        return rows;
    }

    @Test
    void fitTargetsAndZonesMatch144NodeCases() {
        for (var c : docs(fixture.get("fit"))) {
            double target =
                    FitPolicy.target(text(c, "preference"), text(c, "intent"), text(c, "zone"));
            same(c.get("target"), target);
            same(
                    c.get("result"),
                    FitPolicy.zone(
                            FitPolicy.positive(c.get("garment")),
                            FitPolicy.positive(c.get("body")),
                            target,
                            text(c, "zone")));
        }
    }

    @Test
    void fallbackAndDiversityMatch27NodeScenarios() {
        for (var c : docs(fixture.get("outfit"))) {
            var products = docs(c.get("products"));
            String prompt = text(c, "prompt");
            int count = (int) number(c.get("count"));
            same(c.get("roles"), products.stream().map(OutfitPolicy::role).toList());
            same(c.get("fallback"), OutfitPolicy.fallback(products, prompt, count));
            same(
                    c.get("diverseProducts"),
                    OutfitPolicy.diverseProducts(products, 8, count).stream()
                            .map(p -> p.get("id"))
                            .toList());
            same(
                    c.get("diversified"),
                    OutfitPolicy.diversify(
                            obj(c.get("recommendation")),
                            products,
                            prompt,
                            count,
                            new com.miroir.domain.styling.OutfitBudget(
                                    number(at(c, "budget.min")), number(at(c, "budget.max")))));
        }
    }

    @Test
    void dashboardFinanceAndRefundsMatchNode() {
        for (var c : docs(fixture.get("dashboard"))) {
            var i = obj(c.get("input"));
            same(
                    c.get("expected"),
                    ShopAnalyticsPolicy.dashboard(
                            obj(i.get("shop")),
                            text(i, "normalizedRange"),
                            obj(i.get("analytics")),
                            rows(i, "orders"),
                            rows(i, "products"),
                            rows(i, "fitEvents"),
                            rows(i, "fitFeedback"),
                            rows(i, "returns"),
                            rows(i, "costSnapshots"),
                            rows(i, "financeReturns"),
                            date(fixture.get("now"))));
        }
    }
}
