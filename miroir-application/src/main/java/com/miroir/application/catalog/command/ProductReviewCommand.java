package com.miroir.application.catalog.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ProductReviewCommand(
        Double rating, String comment, String fitFeedback, String context) {}
