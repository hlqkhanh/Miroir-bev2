package com.miroir.config;

import com.miroir.application.reporting.ShopAnalyticsSupport;
import com.miroir.application.shared.Store;
import com.miroir.application.styling.*;
import com.miroir.application.styling.usecase.RecommendOutfitUseCase;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

import java.util.Map;

@Configuration
public class StylistWorkflowConfig {
    @Bean
    public FashionMemorySupport fashionMemory(
            Store store,
            com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase feedback) {
        return new FashionMemorySupport(store, feedback);
    }

    @Bean
    public RetrievalSupport retrieval(Store store, AiGateway ai, Environment e,
            com.miroir.application.catalog.image.ProductImageSearch imageSearch) {
        return new RetrievalSupport(
                store,
                ai,
                Boolean.parseBoolean(e.getProperty("STYLIST_DEMO_INCLUDE_ZERO_STOCK", "false")),
                Map.of(
                        "products",
                        e.getProperty("MONGODB_PRODUCT_VECTOR_INDEX", "products_embedding_index"),
                        "outfits",
                        e.getProperty("MONGODB_OUTFIT_VECTOR_INDEX", "outfits_embedding_index"),
                        "fashion_rules",
                        e.getProperty(
                                "MONGODB_FASHION_RULE_VECTOR_INDEX",
                                "fashion_rules_embedding_index")), imageSearch);
    }

    @Bean
    public RecommendOutfitUseCase recommendOutfit(
            RetrievalSupport r, FashionMemorySupport m, AiGateway a, ShopAnalyticsSupport s) {
        return new RecommendOutfitUseCase(r, m, a, s);
    }
}
