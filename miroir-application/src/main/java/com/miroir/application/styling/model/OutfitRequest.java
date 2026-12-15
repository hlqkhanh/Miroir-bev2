package com.miroir.application.styling.model;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.command.MeasurementsInput;
import com.miroir.application.styling.command.*;
import com.miroir.domain.styling.OutfitBudget;

import java.util.*;

public record OutfitRequest(
        String prompt,
        int desiredOutfitCount,
        String gender,
        String occasion,
        String bodyShape,
        String skinTone,
        String feedback,
        List<String> stylePreferences,
        String profileBodyShape,
        String profileSkinTone,
        MeasurementsInput profileMeasurements,
        BudgetInput budget) {
    private static <T> T first(T first, T second) {
        return first != null ? first : second;
    }

    public static OutfitRequest normalize(OutfitRecommendationCommand input) {
        require(input != null, 400, "Request body is required.");
        require(!str(input.prompt()).isBlank(), 400, "prompt is required.");
        var profile = Objects.requireNonNullElseGet(input.profile(), StyleProfileInput::empty);
        boolean separate = input.profile() != null;
        Double requested = input.desiredOutfitCount();
        int count =
                requested == null
                                || !Double.isFinite(requested)
                                || requested != Math.floor(requested)
                        ? 5
                        : (int) Math.min(5, Math.max(1, requested));
        return new OutfitRequest(
                input.prompt().trim(),
                count,
                first(input.gender(), profile.gender()),
                first(profile.occasion(), input.occasion()),
                first(profile.bodyShape(), input.bodyShape()),
                first(profile.skinTone(), input.skinTone()),
                first(profile.feedback(), input.feedback()),
                first(profile.stylePreferences(), input.stylePreferences()),
                separate ? profile.bodyShape() : input.bodyShape(),
                separate ? profile.skinTone() : input.skinTone(),
                separate ? profile.measurements() : input.measurements(),
                input.budget());
    }

    public List<String> styleTokens() {
        return listOrEmpty(stylePreferences);
    }

    public double minimumPrice() {
        return budget == null || budget.min() == null ? 0 : budget.min();
    }

    public double maximumPrice() {
        return budget == null || budget.max() == null ? 0 : budget.max();
    }

    public OutfitBudget totalBudget() {
        return new OutfitBudget((long) minimumPrice(), (long) maximumPrice());
    }

    public Object genderParameter() {
        return str(gender);
    }
}
