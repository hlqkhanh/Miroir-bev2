package com.miroir.application.reporting.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ShopEventCommand(
        String shopId,
        String productId,
        String userId,
        String eventType,
        String sessionId,
        Map<String, Object> metadata) {}
