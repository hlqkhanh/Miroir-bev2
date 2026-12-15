package com.miroir.application.styling;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.styling.FitPolicy;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

public final class FitSupport {
    private final ReadStore store;
    private final com.miroir.application.styling.usecase.RecordFitFeedbackUseCase feedback;

    public FitSupport(
            ReadStore s, com.miroir.application.styling.usecase.RecordFitFeedbackUseCase feedback) {
        this.feedback = feedback;
        store = s;
    }

    private String actor(String user) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(user.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public com.miroir.domain.styling.FitModels.Recommendation recommend(
            String userId,
            com.miroir.application.styling.command.FitRecommendationCommand inputCommand) {
        var user = store.one("users", m("id", userId));
        var product =
                store.one("products", m("id", inputCommand.productId(), "status", "published"));
        require(user != null && product != null, 404, "Product was not found.");
        var stored = obj(user.get("profile"));
        var base = obj(stored.get("measurements"));
        var override =
                java.util.Objects.requireNonNullElseGet(
                        inputCommand.profileOverride(),
                        com.miroir.application.styling.command.StyleProfileInput::empty);
        var nested =
                java.util.Objects.requireNonNullElseGet(
                        override.measurements(),
                        com.miroir.application.shared.command.MeasurementsInput::empty);
        var measurements =
                new com.miroir.domain.styling.FitModels.Measurements(
                        measurement(override.height(), nested.height(), base.get("height")),
                        measurement(override.weight(), nested.weight(), base.get("weight")),
                        measurement(override.bust(), nested.bust(), base.get("bust")),
                        measurement(override.waist(), nested.waist(), base.get("waist")),
                        measurement(override.hips(), nested.hips(), base.get("hips")),
                        measurement(override.shoulder(), nested.shoulder(), base.get("shoulder")));
        var profile =
                new com.miroir.domain.styling.FitModels.Profile(
                        stored.get("fitConsentAt") != null,
                        (override.fitPreference() != null)
                                ? str(override.fitPreference())
                                : text(stored, "fitPreference"),
                        measurements);
        var variants =
                docs(product.get("variants")).stream()
                        .map(
                                v ->
                                        new com.miroir.domain.styling.FitModels.Variant(
                                                text(v, "id"),
                                                text(v, "size"),
                                                !Boolean.FALSE.equals(v.get("active")),
                                                FitPolicy.positive(v.get("stockQuantity")),
                                                new com.miroir.domain.styling.FitModels.Garment(
                                                        FitPolicy.positive(
                                                                at(v, "fitMeasurements.chest")),
                                                        FitPolicy.positive(
                                                                at(v, "fitMeasurements.waist")),
                                                        FitPolicy.positive(
                                                                at(v, "fitMeasurements.hips")),
                                                        FitPolicy.positive(
                                                                at(
                                                                        v,
                                                                        "fitMeasurements.shoulder")))))
                        .toList();
        var snapshot =
                new com.miroir.domain.styling.FitModels.Product(
                        text(product, "fitCategory"), text(product, "fitIntent"), variants);
        return DomainFailures.translate(
                () ->
                        com.miroir.domain.styling.FitRecommendationPolicy.evaluate(
                                profile, snapshot, str(inputCommand.fitPreference())));
    }

    private static double measurement(Double top, Double nested, Object stored) {
        double value =
                (top != null)
                        ? numberValue(top)
                        : (nested != null) ? numberValue(nested) : FitPolicy.positive(stored);
        return Double.isFinite(value) && value > 0 ? value : 0;
    }

    public Map<String, Object> event(
            String userId, com.miroir.application.styling.command.FitEventCommand inputCommand) {
        return feedback.event(
                new com.miroir.domain.styling.FitObservation(
                        id(),
                        actor(userId),
                        str(inputCommand.productId()).trim(),
                        str(inputCommand.shopId()).trim(),
                        str(inputCommand.variantId()).trim(),
                        str(inputCommand.type()),
                        str(inputCommand.dataStatus()).trim(),
                        str(inputCommand.confidence()).trim(),
                        java.time.Instant.now()));
    }

    public Map<String, Object> feedback(
            String userId,
            String order,
            com.miroir.application.styling.command.FitFeedbackCommand inputCommand) {
        return feedback.execute(
                userId,
                actor(userId),
                order,
                str(inputCommand.variantId()),
                str(inputCommand.outcome()));
    }
}
