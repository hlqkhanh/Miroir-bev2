package com.miroir.application.commerce.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record OrderActionCommand(
        String status,
        String action,
        String reason,
        Boolean approved,
        String instructions,
        String message) {}
