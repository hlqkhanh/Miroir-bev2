package com.miroir.application.returns.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ReturnActionCommand(
        String message, Boolean approved, String reason, String instructions) {}
