package com.miroir.application.reporting.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CustomerReportQuery(
        String range, String month, String page, String search, String status) {}
