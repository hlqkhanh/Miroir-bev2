package com.miroir.application.identity.model;

import com.miroir.application.identity.command.ProfileCommand;
import com.miroir.application.shared.command.MeasurementsInput;
import com.miroir.domain.shared.Change;

import java.time.Instant;
import java.util.*;

public record ProfileChanges(
        Change<String> gender,
        Change<String> bodyShape,
        Change<String> skinTone,
        Change<String> modelImageUrl,
        Change<String> modelImagePublicId,
        Change<String> fitPreference,
        Change<List<String>> stylePreferences,
        Change<Measurements> measurements,
        Change<Instant> fitConsentAt) {
    public record Measurements(
            Double height, Double weight, Double bust, Double waist, Double hips, Double shoulder) {
        public boolean empty() {
            return height == null
                    && weight == null
                    && bust == null
                    && waist == null
                    && hips == null
                    && shoulder == null;
        }
    }

    private static Change<String> text(String value) {
        return value == null ? Change.unchanged() : Change.set(value.trim());
    }

    private static Double positive(Double root, Double nested) {
        Double value = root != null ? root : nested;
        return value != null && Double.isFinite(value) && value > 0 ? value : null;
    }

    public static ProfileChanges normalize(ProfileCommand input, Instant now) {
        var nested = Objects.requireNonNullElseGet(input.measurements(), MeasurementsInput::empty);
        var measures =
                new Measurements(
                        positive(input.height(), nested.height()),
                        positive(input.weight(), nested.weight()),
                        positive(input.bust(), nested.bust()),
                        positive(input.waist(), nested.waist()),
                        positive(input.hips(), nested.hips()),
                        positive(input.shoulder(), nested.shoulder()));
        return new ProfileChanges(
                text(input.gender()),
                text(input.bodyShape()),
                text(input.skinTone()),
                text(input.modelImageUrl()),
                text(input.modelImagePublicId()),
                text(input.fitPreference()),
                input.stylePreferences() == null
                        ? Change.unchanged()
                        : Change.set(
                                input.stylePreferences().stream()
                                        .filter(Objects::nonNull)
                                        .map(String::trim)
                                        .filter(value -> !value.isEmpty())
                                        .toList()),
                measures.empty() ? Change.unchanged() : Change.set(measures),
                input.fitConsent() == null
                        ? Change.unchanged()
                        : Change.set(input.fitConsent() ? now : null));
    }
}
