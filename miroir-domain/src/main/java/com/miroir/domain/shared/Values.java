package com.miroir.domain.shared;

import java.util.*;

public final class Values {
    private Values() {}

    public static <T> List<T> listOrEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    public static <K, V> Map<K, V> mapOrEmpty(Map<K, V> values) {
        return values == null ? Map.of() : values;
    }

    public static Map<String, Object> m(Object... pairs) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) r.put((String) pairs[i], pairs[i + 1]);
        return r;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object x) {
        return x instanceof Map<?, ?> ? (Map<String, Object>) x : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object x) {
        return x instanceof List<?> ? (List<Object>) x : new ArrayList<>();
    }

    public static List<Map<String, Object>> docs(Object x) {
        return arr(x).stream().map(Values::obj).toList();
    }

    public static String str(Object x) {
        return x == null ? "" : String.valueOf(x);
    }

    public static String text(Map<String, Object> x, String k) {
        return str(x.get(k));
    }

    public static long number(Object x) {
        if (x instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(str(x));
        } catch (Exception e) {
            return 0;
        }
    }

    public static boolean yes(Object x) {
        return Boolean.TRUE.equals(x);
    }

    public static String id() {
        return UUID.randomUUID().toString();
    }

    public static Date now() {
        return new Date();
    }

    public static Map<String, Object> copy(Map<String, Object> x) {
        return new LinkedHashMap<>(x);
    }

    public static Map<String, Object> pick(Map<String, Object> x, String... keys) {
        Map<String, Object> y = m();
        for (String k : keys) if (x.containsKey(k)) y.put(k, x.get(k));
        return y;
    }

    public static Object at(Map<String, Object> x, String path) {
        Object y = x;
        for (String key : path.split("\\.")) y = obj(y).get(key);
        return y;
    }
}
