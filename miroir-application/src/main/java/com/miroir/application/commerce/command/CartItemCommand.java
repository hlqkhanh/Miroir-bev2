package com.miroir.application.commerce.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CartItemCommand(String productId, String variantId, Double quantity) {}
