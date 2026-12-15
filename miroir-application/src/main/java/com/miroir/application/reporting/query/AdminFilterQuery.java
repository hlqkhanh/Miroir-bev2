package com.miroir.application.reporting.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record AdminFilterQuery(String status, String search, String category, String shopId) {}
