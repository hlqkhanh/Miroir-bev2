package com.miroir.application.styling.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record TryOnCommand(String tryOnType, Double batchSize, String productId) {}
