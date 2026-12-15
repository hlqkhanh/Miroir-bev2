package com.miroir.infrastructure.reporting;

import com.miroir.application.reporting.ReportAssetsPort;
import com.miroir.application.shared.JsonPort;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ReportAssetsAdapter implements ReportAssetsPort {
    private final JsonPort json;
    private final String prompt, demo;

    public ReportAssetsAdapter(JsonPort j) {
        json = j;
        prompt = read("prompts/strategy.txt");
        demo = read("prompts/strategy-demo.json");
    }

    private String read(String name) {
        try (var in = getClass().getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("Missing report asset: " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String strategyInstruction() {
        return prompt;
    }

    public Map<String, Object> strategyDemo() {
        return json.decode(demo);
    }
}
