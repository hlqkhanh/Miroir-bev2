package com.miroir.application.styling.command;

import com.miroir.application.shared.command.MeasurementsInput;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record OutfitRecommendationCommand(
        String prompt,
        String gender,
        Double desiredOutfitCount,
        String occasion,
        String bodyShape,
        String skinTone,
        String feedback,
        List<String> stylePreferences,
        BudgetInput budget,
        StyleProfileInput profile,
        MeasurementsInput measurements) {}
