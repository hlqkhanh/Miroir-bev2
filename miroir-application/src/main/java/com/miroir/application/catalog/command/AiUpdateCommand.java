package com.miroir.application.catalog.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record AiUpdateCommand(List<String> productIds) {}
