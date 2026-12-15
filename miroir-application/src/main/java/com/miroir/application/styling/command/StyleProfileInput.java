package com.miroir.application.styling.command;

import com.miroir.application.shared.command.MeasurementsInput;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record StyleProfileInput(
        String gender,
        String bodyShape,
        String skinTone,
        String occasion,
        String feedback,
        List<String> stylePreferences,
        String fitPreference,
        MeasurementsInput measurements,
        Double height,
        Double weight,
        Double bust,
        Double waist,
        Double hips,
        Double shoulder) {
    public static StyleProfileInput empty() {
        return new StyleProfileInput(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
