package com.miroir.application.shared;

import java.util.*;

public interface Store extends ReadStore {
    Map<String, Object> one(String collection, Map<String, Object> filter);

    List<Map<String, Object>> find(
            String collection,
            Map<String, Object> filter,
            Map<String, Object> sort,
            int skip,
            int limit);

    long count(String collection, Map<String, Object> filter);

    void insert(String collection, Map<String, Object> document);

    long update(
            String collection,
            Map<String, Object> filter,
            Map<String, Object> update,
            boolean many,
            boolean upsert);

    long delete(String collection, Map<String, Object> filter, boolean many);

    List<Map<String, Object>> aggregate(String collection, List<Map<String, Object>> pipeline);
}
