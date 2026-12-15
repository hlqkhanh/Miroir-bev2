package com.miroir.application.styling.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record FitFeedbackCommand(String variantId, String outcome) {}
