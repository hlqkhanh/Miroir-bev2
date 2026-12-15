package com.miroir.application.styling.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record FitEventCommand(
        String productId,
        String shopId,
        String variantId,
        String type,
        String dataStatus,
        String confidence) {}
