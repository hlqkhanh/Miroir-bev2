package com.miroir.infrastructure;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.miroir.domain.reporting.*;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

class NodeReportParityTest {
    private static Map<String, Object> fixture;

    @BeforeAll
    static void load() throws Exception {
        try (var in = NodeReportParityTest.class.getResourceAsStream("/node-report-parity.json")) {
            assertNotNull(in);
            fixture =
                    new JacksonJsonAdapter()
                            .decode(new String(in.readAllBytes(), StandardCharsets.UTF_8));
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
        if (v instanceof List<?> l) return l.stream().map(NodeReportParityTest::canonical).toList();
        return v;
    }

    private static Object dates(Object v) {
        if (v instanceof Map<?, ?> m) {
            var out = m();
            m.forEach((k, value) -> out.put(str(k), dates(value)));
            return out;
        }
        if (v instanceof List<?> l) return l.stream().map(NodeReportParityTest::dates).toList();
        if (v instanceof String s && s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T.*Z"))
            return Date.from(Instant.parse(s));
        return v;
    }

    @Test
    void adviceMatches12NodeRuleScenarios() {
        for (var c : docs(fixture.get("advice")))
            assertEquals(
                    canonical(c.get("expected")),
                    canonical(AdvicePolicy.build(obj(c.get("dashboard")))));
    }

    @Test
    void revenueMatches6NodeScenarios() {
        for (var c : docs(fixture.get("revenue"))) {
            var i = obj(dates(c.get("input")));
            assertEquals(
                    canonical(c.get("expected")),
                    canonical(
                            RevenuePolicy.summarize(
                                    docs(i.get("orders")),
                                    docs(i.get("owners")),
                                    docs(i.get("shops")),
                                    docs(i.get("invoices")),
                                    docs(i.get("plans")))));
        }
    }
}
