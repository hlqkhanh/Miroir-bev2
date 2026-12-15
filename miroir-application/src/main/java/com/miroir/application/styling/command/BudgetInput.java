package com.miroir.application.styling.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record BudgetInput(Double min, Double max, Double total) {
    public static BudgetInput empty() {
        return new BudgetInput(null, null, null);
    }
}
