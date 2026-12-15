package com.miroir.application.commerce.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record BuyNowLineInput(String productId, String variantId, Double quantity) {
    public static BuyNowLineInput empty() {
        return new BuyNowLineInput(null, null, null);
    }
}
