package com.miroir.application.styling;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.ReadStore;

import java.util.*;

public final class FashionMemorySupport {
    private final ReadStore store;
    private final com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase feedback;

    public FashionMemorySupport(
            ReadStore s,
            com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase feedback) {
        this.feedback = feedback;
        store = s;
    }

    public Map<String, Object> get(String userId) {
        return userId == null || userId.isBlank()
                ? null
                : store.one("user_fashion_memory", m("userId", userId));
    }

    public Map<String, Object> feedback(
            com.miroir.application.styling.command.FashionFeedbackCommand inputCommand) {
        var input = inputCommand;
        String event = str(input.eventType()), userId = str(input.userId());
        require(!event.isBlank(), 400, "eventType is required.");
        if (userId.isBlank()) return null;
        var ids = listOrEmpty(input.productIds());
        var products =
                ids.isEmpty()
                        ? List.<Map<String, Object>>of()
                        : store.find(
                                "products",
                                m("id", m("$in", listOrEmpty(input.productIds()))),
                                m(),
                                0,
                                0);
        Set<Object> styles = new LinkedHashSet<>(),
                colors = new LinkedHashSet<>(),
                categories = new LinkedHashSet<>();
        String fit = "";
        for (var p : products) {
            styles.addAll(arr(p.getOrDefault("styleTags", p.get("style_tags"))));
            colors.addAll(arr(p.get("colors")));
            if (!text(p, "category").isBlank()) categories.add(p.get("category"));
            if (fit.isEmpty()) fit = str(p.getOrDefault("fitType", p.get("fit_type")));
        }
        styles.removeIf(v -> str(v).isBlank());
        colors.removeIf(v -> str(v).isBlank());
        return feedback.execute(
                new com.miroir.domain.styling.FashionPreferenceFeedback(
                        userId,
                        event,
                        ids.stream().map(com.miroir.domain.shared.Values::str).toList(),
                        styles.stream().map(com.miroir.domain.shared.Values::str).toList(),
                        colors.stream().map(com.miroir.domain.shared.Values::str).toList(),
                        categories.stream().map(com.miroir.domain.shared.Values::str).toList(),
                        fit,
                        java.time.Instant.now()),
                new com.miroir.application.styling.model.FashionFeedbackMetadata(
                        (input.outfitId() != null)
                                ? com.miroir.domain.shared.Change.set(input.outfitId())
                                : com.miroir.domain.shared.Change.unchanged(),
                        (input.reason() != null)
                                ? com.miroir.domain.shared.Change.set(input.reason())
                                : com.miroir.domain.shared.Change.unchanged()));
    }
}
