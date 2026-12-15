package com.miroir.application.shared;

import java.util.*;

/**
 * Compatibility read projections. Business changes use typed repositories and Spring transactions.
 */
public interface ReadStore {
    Map<String, Object> one(String collection, Map<String, Object> filter);

    List<Map<String, Object>> find(
            String collection,
            Map<String, Object> filter,
            Map<String, Object> sort,
            int skip,
            int limit);

    long count(String collection, Map<String, Object> filter);

    List<Map<String, Object>> aggregate(String collection, List<Map<String, Object>> pipeline);
}
