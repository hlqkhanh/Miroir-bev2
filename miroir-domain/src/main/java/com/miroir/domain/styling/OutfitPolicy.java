package com.miroir.domain.styling;

import static com.miroir.domain.shared.Values.*;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

public final class OutfitPolicy {
    private OutfitPolicy() {}

    private static final List<String> CORE = List.of("top", "bottom", "one-piece");

    private static String normalized(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("[\\u0300-\\u036f]", "")
                .replaceAll("[đĐ]", "d")
                .toLowerCase(Locale.ROOT);
    }

    private static boolean match(String s, String regex) {
        return Pattern.compile(regex).matcher(s).find();
    }

    private static String description(Map<String, Object> p) {
        return normalized(text(p, "category") + " " + text(p, "name"));
    }

    public static String role(Map<String, Object> p) {
        String t = description(p);
        boolean set = match(t, "\\b(set|sets|bo|co-ord|coord)\\b");
        if (set
                && match(t, "\\b(ao|top|shirts?|blouse|camisole|croptop|tank)\\b")
                && match(t, "\\b(quan|chan vay|skirt|pants?|shorts?|trousers?)\\b"))
            return "one-piece";
        if (match(t, "\\b(dress(?:es)?|dam|jumpsuits?)\\b")) return "one-piece";
        if (set && match(t, "\\b(hai day|2 day|camisole|tank|bralette|ao ong|croptop|crop top)\\b"))
            return "top";
        if (match(t, "\\b(jacket|blazer|cardigan|coat|hoodie|ao khoac)\\b")) return "outerwear";
        if (match(t, "\\b(pants?|trousers?|jeans?|shorts?|skirt|culottes?|quan|chan vay)\\b"))
            return "bottom";
        if (match(
                t,
                "\\b(top|shirts?|t-shirt|tee|blouse|sweater|polo|camisole|tank|ao thun|ao so mi|ao len|ao"
                        + " hai day)\\b")) return "top";
        if (match(t, "\\b(shoes?|sneakers?|heels?|boots?|sandals?|giay|dep)\\b")) return "shoes";
        if (match(t, "\\b(bag|belt|hat|scarf|jewelry|tui|that lung|mu|khan)\\b"))
            return "accessory";
        return "other";
    }

    private static String gender(Map<String, Object> p) {
        String g = normalized(text(p, "gender"));
        return java.util.Arrays.asList("male", "men", "nam").contains(g)
                ? "male"
                : java.util.Arrays.asList("female", "women", "nu").contains(g) ? "female" : "";
    }

    public static boolean compatible(List<Map<String, Object>> products) {
        return products.stream()
                        .map(OutfitPolicy::gender)
                        .filter(s -> !s.isEmpty())
                        .distinct()
                        .count()
                <= 1;
    }

    private static boolean bundle(Map<String, Object> p) {
        return match(description(p), "\\b(set|sets|bo|co-ord|coord)\\b");
    }

    private static String signature(List<Map<String, Object>> products) {
        return products.stream()
                .map(p -> text(p, "id"))
                .sorted()
                .collect(java.util.stream.Collectors.joining("|"));
    }

    private static String reason(Map<String, Object> p, String prompt) {
        String name = text(p, "name");
        return switch (role(p)) {
            case "top" -> name + " là lớp áo chính, phù hợp với yêu cầu “" + prompt + "”.";
            case "bottom" -> name + " hoàn thiện phần thân dưới và tạo tỷ lệ cân đối cho set đồ.";
            case "outerwear" -> name + " được dùng làm lớp khoác để hoàn thiện tổng thể.";
            case "one-piece" ->
                    name + " tạo thành trang phục liền mạch cho yêu cầu “" + prompt + "”.";
            case "shoes" -> name + " bổ sung phần giày cho set đồ.";
            case "accessory" -> name + " là điểm nhấn phụ kiện cho tổng thể.";
            default -> name + " là lựa chọn bổ sung từ catalog hiện có.";
        };
    }

    private record Candidate(List<Map<String, Object>> items, String type) {}

    private static void candidate(
            List<Candidate> out, Set<String> seen, List<Map<String, Object>> items, String type) {
        var clean = items.stream().filter(Objects::nonNull).toList();
        var main = clean.stream().filter(p -> CORE.contains(role(p))).toList();
        if (!compatible(main)) return;
        Map<Object, Map<String, Object>> unique = new LinkedHashMap<>();
        for (var p : clean) {
            var test = new ArrayList<>(main);
            test.add(p);
            if (compatible(test)) unique.put(p.get("id"), p);
        }
        var products = new ArrayList<>(unique.values());
        if (!products.isEmpty() && seen.add(signature(products)))
            out.add(new Candidate(products, type));
    }

    private static Map<String, Object> cyclic(List<Map<String, Object>> items, int i) {
        return items.isEmpty() ? null : items.get(i % items.size());
    }

    public static List<Map<String, Object>> fallback(
            List<Map<String, Object>> products, String prompt, int count) {
        Map<String, List<Map<String, Object>>> buckets = new LinkedHashMap<>();
        for (String k :
                List.of("top", "bottom", "outerwear", "one-piece", "shoes", "accessory", "other"))
            buckets.put(k, new ArrayList<>());
        for (var p : products) buckets.get(role(p)).add(p);
        var tops = buckets.get("top");
        var bottoms = buckets.get("bottom");
        var outer = buckets.get("outerwear");
        tops.sort(Comparator.comparing(OutfitPolicy::bundle));
        if (match(normalized(prompt), "sinh nhat|du tiec|party|birthday|event"))
            bottoms.sort(
                    Comparator.comparingInt(p -> match(description(p), "skirt|chan vay") ? 0 : 1));
        boolean layers =
                match(
                        normalized(prompt),
                        "\\b(ao khoac|jacket|blazer|cardigan|coat|layer|mua dong|troi lanh)\\b");
        List<Candidate> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < buckets.get("one-piece").size(); i++)
            candidate(
                    candidates,
                    seen,
                    Arrays.asList(
                            buckets.get("one-piece").get(i), layers ? cyclic(outer, i) : null),
                    "one-piece");
        for (int i = 0; i < Math.max(tops.size(), bottoms.size()); i++) {
            var top = cyclic(tops, i);
            var bottom = cyclic(bottoms, i);
            if (top != null && bottom != null)
                candidate(
                        candidates,
                        seen,
                        Arrays.asList(top, bottom, layers ? cyclic(outer, i) : null),
                        "separates");
        }
        for (var top : tops)
            for (var bottom : bottoms) {
                if (candidates.size() >= count) break;
                candidate(
                        candidates,
                        seen,
                        Arrays.asList(
                                top, bottom, layers ? cyclic(outer, candidates.size()) : null),
                        "separates");
            }
        if (candidates.isEmpty()) {
            List<Map<String, Object>> single = new ArrayList<>();
            for (String k : List.of("top", "bottom", "outerwear", "other"))
                single.addAll(buckets.get(k));
            for (var p : single.stream().limit(count).toList())
                candidate(candidates, seen, List.of(p), "single");
        }
        candidates.sort(Comparator.comparingInt(c -> "separates".equals(c.type()) ? 0 : 1));
        List<Map<String, Object>> result = new ArrayList<>();
        for (var c : candidates.stream().limit(count).toList()) {
            int i = result.size() + 1;
            String names =
                    c.items().stream()
                            .map(p -> text(p, "name"))
                            .collect(java.util.stream.Collectors.joining(" + "));
            String title =
                    switch (c.type()) {
                        case "single" -> "Gợi ý sản phẩm: " + names;
                        case "one-piece" -> "Set phối sẵn " + i;
                        default -> "Phối đồ " + i;
                    };
            result.add(
                    m(
                            "id",
                            "fallback-outfit-" + i,
                            "title",
                            title,
                            "score",
                            Math.max(72, 84 - (i - 1) * 2),
                            "items",
                            c.items().stream()
                                    .map(
                                            p ->
                                                    m(
                                                            "productId",
                                                            p.get("id"),
                                                            "reason",
                                                            reason(p, prompt)))
                                    .toList(),
                            "whyItMatches",
                            "single".equals(c.type())
                                    ? "Catalog hiện chỉ đủ dữ liệu để đề xuất riêng "
                                            + names
                                            + "; đây chưa phải một outfit hoàn chỉnh."
                                    : "Kết hợp "
                                            + names
                                            + " thành một set có lớp chính và phần thân dưới rõ ràng cho yêu cầu “"
                                            + prompt
                                            + "”.",
                            "fitWarnings",
                            List.of(),
                            "fashionTips",
                            List.of(
                                    "Kiểm tra màu, size và biến thể còn hàng trước khi thêm vào giỏ.")));
        }
        return result;
    }

    private static double score(Map<String, Object> p) {
        return com.miroir.domain.catalog.ProductPolicy.numberValue(
                p.getOrDefault("rerankScore", p.getOrDefault("vectorScore", 0)));
    }

    public static List<Map<String, Object>> diverseProducts(
            List<Map<String, Object>> products, int limit, int coreTarget) {
        Map<Object, Map<String, Object>> unique = new LinkedHashMap<>();
        products.forEach(p -> unique.put(p.get("id"), p));
        var remaining = new ArrayList<>(unique.values());
        List<Map<String, Object>> selected = new ArrayList<>();
        Map<Object, Integer> shops = new HashMap<>();
        Map<String, Integer> roles = new HashMap<>();
        List<String> reserves = new ArrayList<>();
        for (int i = 0; i < coreTarget; i++) reserves.addAll(CORE);
        reserves.addAll(Collections.nCopies(limit, ""));
        for (String role : reserves) {
            if (selected.size() >= limit) break;
            int best = -1;
            double score = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < remaining.size(); i++) {
                var p = remaining.get(i);
                String type = role(p);
                if (!role.isEmpty() && !role.equals(type)) continue;
                double value =
                        score(p)
                                - shops.getOrDefault(p.get("shopId"), 0) * .07
                                - (role.isEmpty() ? roles.getOrDefault(type, 0) * .04 : 0);
                if (value > score) {
                    score = value;
                    best = i;
                }
            }
            if (best < 0) continue;
            var p = remaining.remove(best);
            selected.add(p);
            shops.merge(p.get("shopId"), 1, Integer::sum);
            roles.merge(role(p), 1, Integer::sum);
        }
        return selected;
    }

    public static List<Map<String, Object>> outfits(Map<String, Object> r) {
        if (!docs(r.get("outfits")).isEmpty()) return docs(r.get("outfits"));
        return r.get("recommended_outfit") instanceof Map<?, ?>
                ? List.of(obj(r.get("recommended_outfit")))
                : List.of();
    }

    public static List<String> invalid(Map<String, Object> r, Set<Object> allowed) {
        Set<String> ids = new LinkedHashSet<>();
        List<Map<String, Object>> items = new ArrayList<>(docs(r.get("alternatives")));
        items.addAll(docs(at(r, "recommended_outfit.items")));
        for (var o : outfits(r)) items.addAll(docs(o.get("items")));
        for (var item : items)
            if (!text(item, "productId").isBlank() && !allowed.contains(item.get("productId")))
                ids.add(text(item, "productId"));
        return new ArrayList<>(ids);
    }

    private static Map<String, Object> enrichItem(
            Map<String, Object> item, Map<Object, Map<String, Object>> byId) {
        var p = byId.get(item.get("productId"));
        var out =
                pick(
                        p,
                        "id",
                        "name",
                        "category",
                        "gender",
                        "price",
                        "availability",
                        "status",
                        "shopId",
                        "shop");
        out.putAll(
                m(
                        "colors",
                        p.getOrDefault("colors", List.of()),
                        "sizes",
                        p.getOrDefault("sizes", List.of()),
                        "variants",
                        docs(p.get("variants")).stream()
                                .filter(
                                        v ->
                                                !Boolean.FALSE.equals(v.get("active"))
                                                        && number(v.get("stockQuantity")) > 0)
                                .map(
                                        v -> {
                                            var n = copy(v);
                                            n.remove("costPrice");
                                            return n;
                                        })
                                .toList()));
        if (p.get("imageUrl") != null || p.get("image_url") != null)
            out.put("imageUrl", p.getOrDefault("imageUrl", p.get("image_url")));
        return m("product", out, "reason", item.getOrDefault("reason", ""));
    }

    private static String key(Map<String, Object> o, boolean enriched) {
        return docs(o.get("items")).stream()
                .map(i -> str(enriched ? at(i, "product.id") : i.get("productId")))
                .distinct()
                .sorted()
                .collect(java.util.stream.Collectors.joining("|"));
    }

    private static String visual(Map<String, Object> p) {
        String image = text(p, "imageUrl");
        if (image.isEmpty()) image = text(p, "image_url");
        if (image.isEmpty()) image = text(p, "id");
        return image.split("[?]", 2)[0];
    }

    private static boolean complete(Map<String, Object> o, OutfitBudget budget) {
        var products = docs(o.get("items")).stream().map(i -> obj(i.get("product"))).toList();
        var roles = products.stream().map(OutfitPolicy::role).toList();
        long tops = Collections.frequency(roles, "top"),
                bottoms = Collections.frequency(roles, "bottom"),
                pieces = Collections.frequency(roles, "one-piece");
        boolean structure =
                ((pieces == 1 && tops == 0 && bottoms == 0)
                                || (pieces == 0 && tops == 1 && bottoms == 1))
                        && !roles.contains("other")
                        && Collections.frequency(roles, "outerwear") <= 1;
        long total = products.stream().mapToLong(p -> number(p.get("price"))).sum();
        return structure
                && compatible(products)
                && !(budget.max() > 0 && total > budget.max())
                && !(budget.min() > 0 && total < budget.min());
    }

    public static Map<String, Object> diversify(
            Map<String, Object> recommendation,
            List<Map<String, Object>> products,
            String prompt,
            int count,
            OutfitBudget budget) {
        var ai = outfits(recommendation);
        var fallback = fallback(products, prompt, Math.max(20, count * 6));
        Map<Object, Map<String, Object>> byId = new LinkedHashMap<>();
        products.forEach(p -> byId.put(p.get("id"), p));
        List<Map<String, Object>> candidates =
                new ArrayList<>(ai.stream().limit(count * 2L).toList());
        candidates.addAll(fallback);
        for (int i = 0; i < fallback.size(); i++) {
            var f = copy(fallback.get(i));
            var items =
                    docs(f.get("items")).stream()
                            .filter(item -> CORE.contains(role(byId.get(item.get("productId")))))
                            .toList();
            String names =
                    items.stream()
                            .map(item -> text(byId.get(item.get("productId")), "name"))
                            .collect(java.util.stream.Collectors.joining(" + "));
            f.putAll(
                    m(
                            "id",
                            f.get("id") + "-minimal",
                            "items",
                            items,
                            "title",
                            "Phối đồ " + (i + 1),
                            "whyItMatches",
                            "Kết hợp "
                                    + names
                                    + " thành trang phục hoàn chỉnh cho yêu cầu “"
                                    + prompt
                                    + "”."));
            candidates.add(f);
        }
        List<Map<String, Object>> enriched = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (var o : candidates) {
            Map<Object, Map<String, Object>> unique = new LinkedHashMap<>();
            for (var item : docs(o.get("items")))
                if (byId.containsKey(item.get("productId")))
                    unique.put(item.get("productId"), item);
            var items = unique.values().stream().map(i -> enrichItem(i, byId)).toList();
            var e =
                    m(
                            "id",
                            o.getOrDefault("id", "outfit-" + (enriched.size() + 1)),
                            "title",
                            o.getOrDefault("title", "Outfit " + (enriched.size() + 1)),
                            "score",
                            o.getOrDefault("score", 0),
                            "items",
                            items,
                            "whyItMatches",
                            o.getOrDefault("whyItMatches", ""),
                            "fitWarnings",
                            arr(o.get("fitWarnings")),
                            "fashionTips",
                            arr(o.get("fashionTips")));
            if (!items.isEmpty() && seen.add(key(e, true))) enriched.add(e);
        }
        var filtered = new ArrayList<>(enriched.stream().filter(o -> complete(o, budget)).toList());
        Set<String> preferred = new HashSet<>();
        ai.forEach(o -> preferred.add(key(o, false)));
        Set<String> usedCore = new HashSet<>(), used = new HashSet<>();
        List<Map<String, Object>> selected = new ArrayList<>();
        while (selected.size() < count) {
            int best = -1;
            double score = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < filtered.size(); i++) {
                var o = filtered.get(i);
                var items = docs(o.get("items"));
                if (items.stream()
                        .anyMatch(
                                item ->
                                        CORE.contains(role(obj(item.get("product"))))
                                                && usedCore.contains(
                                                        visual(obj(item.get("product"))))))
                    continue;
                double value =
                        (preferred.contains(key(o, true)) ? 2 : 0)
                                - i * .01
                                - items.stream()
                                                .filter(
                                                        item ->
                                                                used.contains(
                                                                        visual(
                                                                                obj(
                                                                                        item.get(
                                                                                                "product")))))
                                                .count()
                                        * .5;
                if (value > score) {
                    score = value;
                    best = i;
                }
            }
            if (best < 0) break;
            var o = filtered.remove(best);
            selected.add(o);
            for (var item : docs(o.get("items"))) {
                var p = obj(item.get("product"));
                used.add(visual(p));
                if (CORE.contains(role(p))) usedCore.add(visual(p));
            }
        }
        var first = selected.isEmpty() ? m() : selected.getFirst();
        return m(
                "analysis",
                recommendation.getOrDefault(
                        "analysis", m("bodyShape", "", "skinTone", "", "styleMatch", "")),
                "outfits",
                selected,
                "recommended_outfit",
                m(
                        "score",
                        first.getOrDefault("score", 0),
                        "items",
                        first.getOrDefault("items", List.of()),
                        "whyItMatches",
                        first.getOrDefault("whyItMatches", "")),
                "alternatives",
                docs(recommendation.get("alternatives")).stream()
                        .filter(i -> byId.containsKey(i.get("productId")))
                        .map(i -> enrichItem(i, byId))
                        .toList(),
                "fitWarnings",
                arr(recommendation.get("fitWarnings")),
                "fashionTips",
                arr(recommendation.get("fashionTips")));
    }
}
