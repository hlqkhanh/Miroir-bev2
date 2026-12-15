package com.miroir.application.styling.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record FashionFeedbackCommand(
        String eventType, String userId, List<String> productIds, String reason, String outfitId) {}
