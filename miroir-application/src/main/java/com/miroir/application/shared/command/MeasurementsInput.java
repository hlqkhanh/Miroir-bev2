package com.miroir.application.shared.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record MeasurementsInput(
        Double height,
        Double weight,
        Double bust,
        Double waist,
        Double hips,
        Double shoulder,
        Double chest,
        Double length,
        Double sleeveLength,
        Double inseam,
        Double outseam) {
    public static MeasurementsInput empty() {
        return new MeasurementsInput(
                null, null, null, null, null, null, null, null, null, null, null);
    }
}
