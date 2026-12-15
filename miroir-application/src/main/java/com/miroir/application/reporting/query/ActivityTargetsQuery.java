package com.miroir.application.reporting.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ActivityTargetsQuery(String targetMau, String targetViews) {}
