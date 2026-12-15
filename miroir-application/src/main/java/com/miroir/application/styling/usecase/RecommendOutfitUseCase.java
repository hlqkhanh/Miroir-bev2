package com.miroir.application.styling.usecase;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.reporting.ShopAnalyticsSupport;
import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.domain.styling.OutfitPolicy;

import java.util.*;

public final class RecommendOutfitUseCase {
    private final RetrievalSupport retrieval;
    private final FashionMemorySupport memory;
    private final AiGateway ai;
    private final ShopAnalyticsSupport analytics;

    public RecommendOutfitUseCase(
            RetrievalSupport r, FashionMemorySupport m, AiGateway a, ShopAnalyticsSupport s) {
        retrieval = r;
        memory = m;
        ai = a;
        analytics = s;
    }

    private static Object responseValue(Object field, Object fallback) {
        return (field != null) ? field : fallback;
    }

    private int desired(Object input) {
        double n = numberValue(input);
        return !Double.isFinite(n) || n != Math.floor(n) ? 5 : (int) Math.min(5, Math.max(1, n));
    }

    private Map<String, Object> fallback(
            List<Map<String, Object>> products, String prompt, int count) {
        var outfits = OutfitPolicy.fallback(products, prompt, count);
        return m(
                "analysis",
                m(
                        "bodyShape",
                        "",
                        "skinTone",
                        "",
                        "styleMatch",
                        "MIROIR đã xếp hạng các sản phẩm sẵn có trong catalog để tạo gợi ý."),
                "outfits",
                outfits,
                "recommended_outfit",
                outfits.isEmpty()
                        ? m("score", 0, "items", List.of(), "whyItMatches", "")
                        : outfits.getFirst(),
                "alternatives",
                List.of(),
                "fitWarnings",
                List.of(),
                "fashionTips",
                List.of(
                        "Bạn có thể thêm màu sắc, phong cách hoặc ngân sách để nhận gợi ý cụ thể hơn."));
    }

    public Map<String, Object> execute(
            String userId,
            com.miroir.application.styling.command.OutfitRecommendationCommand inputCommand) {
        var request = com.miroir.application.styling.model.OutfitRequest.normalize(inputCommand);
        String prompt = request.prompt();
        int count = request.desiredOutfitCount();
        var userMemory = memory.get(userId);
        var context = retrieval.retrieve(request, userMemory == null ? m() : userMemory);
        var products = docs(context.get("products"));
        if (products.isEmpty())
            return m(
                    "success",
                    true,
                    "noMatch",
                    true,
                    "message",
                    "Không tìm thấy sản phẩm phù hợp với yêu cầu phối đồ này.",
                    "analysis",
                    m(
                            "bodyShape",
                            responseValue(request.profileBodyShape(), ""),
                            "skinTone",
                            responseValue(request.profileSkinTone(), ""),
                            "styleMatch",
                            "Không có ngữ cảnh sản phẩm để tạo gợi ý."),
                    "recommended_outfit",
                    m("score", 0, "items", List.of(), "whyItMatches", ""),
                    "outfits",
                    List.of(),
                    "alternatives",
                    List.of(),
                    "fitWarnings",
                    List.of(),
                    "fashionTips",
                    List.of());
        var generatedProducts =
                products.stream()
                        .limit(30)
                        .map(
                                p -> {
                                    var out =
                                            pick(
                                                    p,
                                                    "id",
                                                    "name",
                                                    "category",
                                                    "gender",
                                                    "price",
                                                    "material",
                                                    "fitType",
                                                    "shop",
                                                    "rerankScore");
                                    for (String k : List.of("colors", "sizes", "styleTags"))
                                        out.put(k, p.getOrDefault(k, List.of()));
                                    out.put(
                                            "occasionTags",
                                            p.getOrDefault(
                                                    "occasionTags",
                                                    p.getOrDefault("occasions", List.of())));
                                    return out;
                                })
                        .toList();
        var payload =
                new com.miroir.application.styling.model.OutfitGenerationInput(
                        request,
                        userId,
                        userMemory == null ? m() : userMemory,
                        generatedProducts,
                        docs(context.get("reviewSummaries")),
                        docs(context.get("fashionRules")),
                        null);
        Map<String, Object> recommendation;
        try {
            recommendation = ai.recommend(payload);
        } catch (RuntimeException e) {
            recommendation = fallback(products, prompt, count);
        }
        Set<Object> allowed = new HashSet<>(products.stream().map(p -> p.get("id")).toList());
        var invalid = OutfitPolicy.invalid(recommendation, allowed);
        if (!invalid.isEmpty()) {
            var correction = payload.withCorrection(invalid);
            try {
                recommendation = ai.recommend(correction);
            } catch (RuntimeException e) {
                recommendation = fallback(products, prompt, count);
            }
            invalid = OutfitPolicy.invalid(recommendation, allowed);
        }
        if (!invalid.isEmpty()) throw new GroundingFailure(invalid);
        var result =
                OutfitPolicy.diversify(
                        recommendation, products, prompt, count, request.totalBudget());
        Map<Object, Map<String, Object>> tracked = new LinkedHashMap<>();
        for (var outfit : docs(result.get("outfits")))
            for (var item : docs(outfit.get("items"))) {
                var p = obj(item.get("product"));
                if (p.get("id") != null && p.get("shopId") != null) tracked.put(p.get("id"), p);
            }
        for (var p : tracked.values()) {
            var metadata =
                    m(
                            "prompt",
                            prompt,
                            "occasion",
                            responseValue(request.occasion(), ""),
                            "profile",
                            m(
                                    "gender",
                                    responseValue(request.gender(), ""),
                                    "bodyShape",
                                    responseValue(request.profileBodyShape(), ""),
                                    "skinTone",
                                    responseValue(request.profileSkinTone(), ""),
                                    "stylePreferences",
                                    responseValue(request.stylePreferences(), List.of())),
                            "productStyleTags",
                            p.getOrDefault("styleTags", List.of()),
                            "productColors",
                            p.getOrDefault("colors", List.of()));
            if ((request.budget() != null))
                metadata.put(
                        "budget", m("min", request.budget().min(), "max", request.budget().max()));
            analytics.track(
                    new com.miroir.application.reporting.command.ShopEventCommand(
                            text(p, "shopId"),
                            text(p, "id"),
                            str(userId),
                            "stylist_product_recommended",
                            null,
                            metadata));
        }
        result.put("success", true);
        if (docs(result.get("outfits")).isEmpty())
            result.putAll(
                    m(
                            "noMatch",
                            true,
                            "message",
                            "Chưa đủ sản phẩm phù hợp để tạo outfit hoàn chỉnh trong ngân sách đã chọn."));
        result.put(
                "retrieval",
                m(
                        "mode",
                        context.getOrDefault("retrievalMode", "vector"),
                        "productCount",
                        products.size(),
                        "outfitCount",
                        arr(context.get("outfits")).size(),
                        "fashionRuleCount",
                        arr(context.get("fashionRules")).size()));
        return result;
    }

    public static final class GroundingFailure extends RuntimeException {
        private final List<String> invalid;

        public GroundingFailure(List<String> invalid) {
            super("Gemini returned product IDs outside the retrieved context after retry.");
            this.invalid = invalid;
        }

        public List<String> invalid() {
            return invalid;
        }
    }
}
