package com.miroir.application.returns.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CaseFilterQuery(String status, String search) {}
