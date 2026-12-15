package com.miroir.application.identity.command;

import com.miroir.application.shared.command.MeasurementsInput;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ProfileCommand(
        String gender,
        String bodyShape,
        String skinTone,
        String modelImageUrl,
        String modelImagePublicId,
        String fitPreference,
        List<String> stylePreferences,
        Double height,
        Double weight,
        Double bust,
        Double waist,
        Double hips,
        Double shoulder,
        MeasurementsInput measurements,
        Boolean fitConsent) {
    public static ProfileCommand forMedia(String url, String publicId) {
        return new ProfileCommand(
                null, null, null, url, publicId, null, null, null, null, null, null, null, null,
                null, null);
    }
}
