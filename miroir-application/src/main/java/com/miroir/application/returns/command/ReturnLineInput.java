package com.miroir.application.returns.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ReturnLineInput(String productId, String variantId, Double quantity) {
    public static ReturnLineInput empty() {
        return new ReturnLineInput(null, null, null);
    }
}
