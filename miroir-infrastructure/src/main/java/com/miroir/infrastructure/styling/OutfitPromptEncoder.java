package com.miroir.infrastructure.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.styling.model.OutfitGenerationInput;

import java.util.*;

/** Provider-specific JSON encoding. This is the only request-to-prompt Map conversion. */
public final class OutfitPromptEncoder {
    private OutfitPromptEncoder() {}

    private static Object value(Object field, Object fallback) {
        return (field != null) ? field : fallback;
    }

    public static Map<String, Object> encode(OutfitGenerationInput input) {
        var request = input.request();
        var profile =
                m(
                        "userId",
                        input.userId() == null ? "" : input.userId(),
                        "measurements",
                        value(request.profileMeasurements(), m()),
                        "bodyShape",
                        value(request.profileBodyShape(), ""),
                        "skinTone",
                        value(request.profileSkinTone(), ""),
                        "gender",
                        value(request.gender(), ""),
                        "stylePreferences",
                        value(request.stylePreferences(), List.of()),
                        "occasion",
                        value(request.occasion(), ""),
                        "feedback",
                        value(request.feedback(), ""));
        if ((request.budget() != null))
            profile.put("budget", m("min", request.budget().min(), "max", request.budget().max()));
        var payload =
                m(
                        "prompt",
                        request.prompt(),
                        "userProfile",
                        profile,
                        "userMemory",
                        input.userMemory(),
                        "desiredOutfitCount",
                        request.desiredOutfitCount(),
                        "retrievedProducts",
                        input.products(),
                        "reviewSummaries",
                        input.reviews(),
                        "retrievedFashionRules",
                        input.rules(),
                        "outputRules",
                        m(
                                "allowedProductIds",
                                input.products().stream().map(p -> p.get("id")).toList(),
                                "productDetailsMustComeFromBackend",
                                true));
        if (input.correction() != null)
            payload.put(
                    "correction",
                    m(
                            "invalidProductIds",
                            input.correction(),
                            "instruction",
                            "Regenerate the same schema using only product IDs from allowedProductIds. Check every productId inside outfits, recommended_outfit, and alternatives."));
        return payload;
    }
}
