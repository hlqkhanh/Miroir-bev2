package com.miroir.application.styling;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.SubscriptionPolicy;
import com.miroir.domain.styling.OutfitPolicy;

import java.text.Normalizer;
import java.util.*;

public final class RetrievalSupport {
    private final ReadStore store;
    private final AiGateway ai;
    private final boolean zeroStock;
    private final Map<String, String> indexes;
    private final com.miroir.application.catalog.image.ProductImageSearch imageSearch;

    public RetrievalSupport(
            ReadStore s, AiGateway a, boolean zeroStock, Map<String, String> indexes) {
        this(s, a, zeroStock, indexes, null);
    }

    public RetrievalSupport(
            ReadStore s,
            AiGateway a,
            boolean zeroStock,
            Map<String, String> indexes,
            com.miroir.application.catalog.image.ProductImageSearch imageSearch) {
        store = s;
        ai = a;
        this.zeroStock = zeroStock;
        this.indexes = indexes;
        this.imageSearch = imageSearch;
    }

    private boolean intersects(Object a, Object b) {
        Set<String> left = new HashSet<>();
        arr(a).forEach(v -> left.add(str(v).toLowerCase(Locale.ROOT)));
        return arr(b).stream().anyMatch(v -> left.contains(str(v).toLowerCase(Locale.ROOT)));
    }

    private double n(Object v) {
        return numberValue(v);
    }

    private String joined(Object values) {
        return arr(values).stream()
                .map(v -> str(v))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    public String query(
            com.miroir.application.styling.model.OutfitRequest request,
            Map<String, Object> memory) {
        List<String> parts = new ArrayList<>();
        parts.add("Prompt: " + request.prompt());
        if (!str(request.occasion()).isBlank()) parts.add("Occasion: " + str(request.occasion()));
        if (!str(request.gender()).isBlank()) parts.add("Gender: " + str(request.gender()));
        if (!str(request.bodyShape()).isBlank())
            parts.add("Body shape: " + str(request.bodyShape()));
        if (!str(request.skinTone()).isBlank()) parts.add("Skin tone: " + str(request.skinTone()));
        if (!request.styleTokens().isEmpty())
            parts.add("Style preferences: " + String.join(", ", request.styleTokens()));
        if (!str(request.feedback()).isBlank()) parts.add("Feedback: " + str(request.feedback()));
        for (var pair :
                List.of(
                        List.of("likedStyles", "Liked styles"),
                        List.of("dislikedStyles", "Disliked styles"),
                        List.of("favoriteColors", "Favorite colors")))
            if (!arr(memory.get(pair.get(0))).isEmpty())
                parts.add(pair.get(1) + ": " + joined(memory.get(pair.get(0))));
        if (!text(memory, "fitPreference").isBlank())
            parts.add("Fit preference: " + memory.get("fitPreference"));
        return String.join("\n", parts);
    }

    private double lexical(Map<String, Object> p, String query) {
        String norm =
                Normalizer.normalize(query, Normalizer.Form.NFD)
                        .replaceAll("[\\u0300-\\u036f]", "")
                        .toLowerCase(Locale.ROOT);
        var tokens =
                Arrays.stream(norm.split("[^a-z0-9]+"))
                        .filter(s -> s.length() > 1)
                        .distinct()
                        .toList();
        if (tokens.isEmpty()) return .1;
        List<String> parts = new ArrayList<>();
        for (String key : List.of("name", "category", "description", "material"))
            if (!text(p, key).isBlank()) parts.add(text(p, key));
        for (String key : List.of("colors", "styleTags", "occasionTags"))
            for (var v :
                    arr(
                            p.getOrDefault(
                                    key, "occasionTags".equals(key) ? p.get("occasions") : null)))
                parts.add(str(v));
        String haystack =
                Normalizer.normalize(String.join(" ", parts), Normalizer.Form.NFD)
                        .replaceAll("[\\u0300-\\u036f]", "")
                        .toLowerCase(Locale.ROOT);
        return Math.min(
                .75,
                .1
                        + (double) tokens.stream().filter(haystack::contains).count()
                                / tokens.size()
                                * .65);
    }

    private double score(
            Map<String, Object> p,
            com.miroir.application.styling.model.OutfitRequest r,
            Map<String, Object> memory,
            Map<String, Object> review) {
        double score = n(p.getOrDefault("vectorScore", 0));
        Object styles = p.getOrDefault("styleTags", p.get("style_tags")),
                occasions = p.getOrDefault("occasionTags", p.get("occasions"));
        String fit = str(p.getOrDefault("fitType", p.get("fit_type")));
        if (intersects(styles, r.styleTokens())) score += .2;
        if (!str(r.occasion()).isBlank() && intersects(occasions, List.of(str(r.occasion()))))
            score += .12;
        if (intersects(p.get("colors"), memory.get("favoriteColors"))) score += .12;
        if (intersects(styles, memory.get("likedStyles"))) score += .12;
        if (!fit.isEmpty() && fit.equals(memory.get("fitPreference"))) score += .08;
        if (yes(at(review, "fitSignals.trueToSize"))) score += .06;
        if (n(at(review, "fitSignals.comfortScore")) >= 4.3) score += .05;
        if (intersects(styles, memory.get("dislikedStyles"))) score -= .2;
        if (intersects(p.get("colors"), memory.get("avoidedColors"))) score -= .2;
        if (arr(memory.get("dislikedCategories")).contains(p.get("category"))) score -= .15;
        return score;
    }

    private List<Map<String, Object>> vector(
            String collection,
            List<Object> vector,
            Map<String, Object> filter,
            int limit,
            int candidates,
            Map<String, Object> post) {
        var search =
                m(
                        "index",
                        indexes.get(collection),
                        "path",
                        "embedding",
                        "queryVector",
                        vector,
                        "numCandidates",
                        candidates,
                        "limit",
                        limit);
        if (filter != null) search.put("filter", filter);
        List<Map<String, Object>> pipeline = new ArrayList<>();
        pipeline.add(m("$vectorSearch", search));
        if (post != null) pipeline.add(m("$match", post));
        pipeline.add(m("$addFields", m("vectorScore", m("$meta", "vectorSearchScore"))));
        pipeline.add(m("$project", m("embedding", 0)));
        return store.aggregate(collection, pipeline);
    }

    private Map<String, Object> sellable() {
        return m(
                "status",
                "published",
                "variants",
                m(
                        "$elemMatch",
                        zeroStock
                                ? m("active", true)
                                : m("active", true, "stockQuantity", m("$gt", 0))));
    }

    private List<Map<String, Object>> withoutEmbedding(List<Map<String, Object>> rows) {
        return rows.stream()
                .map(
                        p -> {
                            var out = copy(p);
                            out.remove("embedding");
                            return out;
                        })
                .toList();
    }

    private Map<String, Object> fallback(
            com.miroir.application.styling.model.OutfitRequest request,
            String query,
            Map<String, Object> filter) {
        var and = new ArrayList<>(docs(filter.get("$and")));
        and.add(sellable());
        var products =
                withoutEmbedding(
                        store.find("products", m("$and", and), m("updatedAt", -1), 0, 240));
        for (var p : products) p.put("vectorScore", lexical(p, query));
        return m(
                "products",
                products,
                "outfits",
                withoutEmbedding(
                        store.find(
                                "outfits",
                                str(request.gender()).isBlank()
                                        ? m()
                                        : m(
                                                "gender",
                                                m(
                                                        "$in",
                                                        List.of(
                                                                request.genderParameter(),
                                                                "unisex"))),
                                m(),
                                0,
                                5)),
                "rules",
                withoutEmbedding(store.find("fashion_rules", m(), m(), 0, 10)));
    }

    public Map<String, Object> retrieve(
            com.miroir.application.styling.model.OutfitRequest request,
            Map<String, Object> memory) {
        Map<Object, Map<String, Object>> eligibleOwners = new HashMap<>();
        for (var o : store.find("shop_owners", m("status", "active"), m(), 0, 0))
            if (SubscriptionPolicy.active(obj(o.get("subscription")))
                    && at(o, "subscription.suspendedAt") == null
                    && "GROWTH"
                            .equals(SubscriptionPolicy.normalize(at(o, "subscription.planCode"))))
                eligibleOwners.put(o.get("id"), o);
        Map<Object, Map<String, Object>> shops = new HashMap<>();
        for (var s :
                store.find(
                        "shops",
                        m(
                                "status",
                                "active",
                                "ownerId",
                                m("$in", new ArrayList<>(eligibleOwners.keySet()))),
                        m(),
                        0,
                        0)) {
            var out = copy(s);
            out.put("planCode", at(eligibleOwners.get(s.get("ownerId")), "subscription.planCode"));
            shops.put(s.get("id"), out);
        }
        String query = query(request, memory);
        List<Map<String, Object>> and = new ArrayList<>();
        double max = request.maximumPrice(), min = request.minimumPrice();
        if (Double.isFinite(max) && max > 0) and.add(m("price", m("$lte", max)));
        if (Double.isFinite(min) && min > 0) and.add(m("price", m("$gte", min)));
        if (!str(request.gender()).isBlank())
            and.add(m("gender", m("$in", List.of(request.genderParameter(), "unisex"))));
        and.add(m("$or", List.of(m("availability", "in_stock"), m("availability", true))));
        and.add(m("shopId", m("$in", new ArrayList<>(shops.keySet()))));
        var filter = m("$and", and);
        if (shops.isEmpty())
            return m(
                    "products",
                    List.of(),
                    "outfits",
                    List.of(),
                    "fashionRules",
                    List.of(),
                    "reviewSummaries",
                    List.of(),
                    "queryText",
                    query,
                    "retrievalMode",
                    "catalog_fallback");
        List<Map<String, Object>> products, outfits, rules;
        String mode = "vector";
        try {
            var vector = ai.embed(query);
            products = vector("products", vector, filter, 120, 600, sellable());
            outfits =
                    vector(
                            "outfits",
                            vector,
                            str(request.gender()).isBlank()
                                    ? null
                                    : m(
                                            "gender",
                                            m("$in", List.of(request.genderParameter(), "unisex"))),
                            5,
                            50,
                            null);
            rules = vector("fashion_rules", vector, null, 10, 50, null);
        } catch (RuntimeException e) {
            boolean missing =
                    java.util.regex.Pattern.compile(
                                    "index.*not found|not.*indexed.*filter|needs to be"
                                        + " indexed|index.*not.*ready",
                                    java.util.regex.Pattern.CASE_INSENSITIVE)
                            .matcher(e.getMessage() == null ? "" : e.getMessage())
                            .find();
            if (!(e instanceof AiFailure a
                            && (a.retryable() || "GEMINI_RATE_LIMITED".equals(a.code())))
                    && !missing) throw e;
            var fallback = fallback(request, query, filter);
            products = docs(fallback.get("products"));
            outfits = docs(fallback.get("outfits"));
            rules = docs(fallback.get("rules"));
            mode = "catalog_fallback";
        }
        if (imageSearch != null) {
            var imageIds =
                    imageSearch.search(
                            new com.miroir.application.catalog.image.ProductImageSearch.Request(
                                    query,
                                    shops.keySet().stream().map(String::valueOf).toList(),
                                    min,
                                    max,
                                    str(request.gender()).isBlank()
                                            ? ""
                                            : str(request.genderParameter())));
            if (!imageIds.isEmpty()) {
                var imageRows =
                        store.find(
                                "products",
                                m("$and", List.of(filter, m("id", m("$in", imageIds)))),
                                m(),
                                0,
                                120);
                Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
                products.forEach(p -> byId.put(text(p, "id"), p));
                imageRows.forEach(p -> byId.putIfAbsent(text(p, "id"), p));
                var fused =
                        com.miroir.domain.catalog.model.ProductRankFusion.fuse(
                                products.stream().map(p -> text(p, "id")).toList(), imageIds, 120);
                products = new ArrayList<>();
                for (var ranked : fused) {
                    if (byId.containsKey(ranked.id())) {
                        var row = copy(byId.get(ranked.id()));
                        row.put("vectorScore", ranked.score());
                        products.add(row);
                    }
                }
                mode += "_image";
            }
        }
        int desired = (int) Math.min(5, Math.max(1, request.desiredOutfitCount()));
        var roles = products.stream().map(OutfitPolicy::role).toList();
        if (mode.startsWith("vector")
                && (products.size() < Math.max(12, desired * 4)
                        || (!roles.contains("one-piece")
                                && !(roles.contains("top") && roles.contains("bottom"))))) {
            var supplement = fallback(request, query, filter);
            Map<Object, Map<String, Object>> merged = new LinkedHashMap<>();
            for (var p : docs(supplement.get("products"))) merged.put(p.get("id"), p);
            for (var p : products) merged.put(p.get("id"), p);
            products = new ArrayList<>(merged.values());
            mode = mode.contains("_image") ? "vector_catalog_image" : "vector_catalog";
        }
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (var p : products) {
            if (!"published".equals(p.get("status"))
                    || !shops.containsKey(p.get("shopId"))
                    || docs(p.get("variants")).stream()
                            .noneMatch(
                                    v ->
                                            yes(v.get("active"))
                                                    && (zeroStock
                                                            || number(v.get("stockQuantity")) > 0)))
                continue;
            var s = shops.get(p.get("shopId"));
            var out = copy(p);
            out.remove("embedding");
            out.remove("imageEmbedding");
            out.remove("imageAi");
            out.put(
                    "variants",
                    docs(p.get("variants")).stream()
                            .map(
                                    v -> {
                                        var next = copy(v);
                                        next.remove("costPrice");
                                        return next;
                                    })
                            .toList());
            out.put("shop", pick(s, "id", "name", "slug", "logoUrl", "planCode"));
            filtered.add(out);
        }
        var reviews =
                filtered.isEmpty()
                        ? List.<Map<String, Object>>of()
                        : store.find(
                                "product_review_summaries",
                                m(
                                        "productId",
                                        m("$in", filtered.stream().map(p -> p.get("id")).toList())),
                                m(),
                                0,
                                0);
        Map<Object, Map<String, Object>> reviewMap = new HashMap<>();
        reviews.forEach(r -> reviewMap.put(r.get("productId"), r));
        for (var p : filtered) {
            boolean pro = "PRO_INSIGHT".equals(at(p, "shop.planCode"));
            double bonus =
                    pro
                            ? (intersects(p.get("styleTags"), request.styleTokens()) ? .08 : 0)
                                    + (Double.isFinite(max) && max > 0 && n(p.get("price")) <= max
                                            ? .04
                                            : 0)
                            : 0;
            p.put("premiumBoostApplied", bonus > 0);
            p.put(
                    "rerankScore",
                    score(p, request, memory, reviewMap.getOrDefault(p.get("id"), m())) + bonus);
        }
        filtered.sort(
                Comparator.<Map<String, Object>>comparingDouble(p -> n(p.get("rerankScore")))
                        .reversed());
        var selected = OutfitPolicy.diverseProducts(filtered, 30, desired);
        var selectedIds = selected.stream().map(p -> p.get("id")).toList();
        return m(
                "products",
                selected,
                "outfits",
                outfits,
                "fashionRules",
                rules,
                "reviewSummaries",
                reviews.stream().filter(r -> selectedIds.contains(r.get("productId"))).toList(),
                "queryText",
                query,
                "retrievalMode",
                mode);
    }
}
