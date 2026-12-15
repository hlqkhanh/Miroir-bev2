package com.miroir.application.commerce.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record OrderFilterQuery(String status, String paymentStatus) {}
