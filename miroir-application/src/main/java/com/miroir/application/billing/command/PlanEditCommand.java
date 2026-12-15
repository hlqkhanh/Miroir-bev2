package com.miroir.application.billing.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record PlanEditCommand(
        Double amount, Boolean trialEnabled, String name, List<String> features) {}
