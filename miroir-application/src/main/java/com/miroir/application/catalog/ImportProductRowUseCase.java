package com.miroir.application.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.catalog.*;

import java.util.*;

public class ImportProductRowUseCase {

    public ImportProductRowUseCase(
            com.miroir.application.catalog.usecase.SaveProductUseCase productCommands,
            ProductEmbeddingPort embeddings) {
        this.productCommands = productCommands;
        this.embeddings = embeddings;
    }

    private final com.miroir.application.catalog.usecase.SaveProductUseCase productCommands;

    private final ProductEmbeddingPort embeddings;

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public java.util.Map<String, Object> execute(
            String id, String shop, java.util.Map<String, Object> fields, boolean create) {
        var edit =
                new com.miroir.domain.catalog.model.Product.Edit(
                        fields.containsKey("name") ? text(fields, "name") : null,
                        fields.containsKey("price")
                                ? new com.miroir.domain.catalog.model.ProductPrice(
                                        ProductPolicy.numberValue(fields.get("price")))
                                : null,
                        fields.containsKey("status") ? text(fields, "status") : null,
                        false);
        var at = ((Date) fields.get("updatedAt")).toInstant();
        var result = productCommands.execute(id, shop, edit, create, true, at, fields);
        embeddings.applyEmbedding(id, fields);
        result.putAll(pick(fields, "embeddingStale", "embeddingTextHash", "embeddingUpdatedAt"));
        return result;
    }
}
