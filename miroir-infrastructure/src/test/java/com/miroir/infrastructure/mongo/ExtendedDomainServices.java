package com.miroir.infrastructure.mongo;

import com.miroir.application.shared.Store;

public final class ExtendedDomainServices {

    private ExtendedDomainServices() {}

    public static com.miroir.application.catalog.CatalogJobCommands jobs(Store store) {
        var repo = new com.miroir.infrastructure.mongo.catalog.MongoCatalogJobRepository(store);
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new com.miroir.application.catalog.CatalogJobCommands(repo, repo));
    }

    public static com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase
            fashionFeedback(Store store) {
        var repo = new com.miroir.infrastructure.mongo.styling.MongoFeedbackRepository(store);
        return com.miroir.infrastructure.mongo.TestTransactions.proxy(
                new com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase(
                        repo, repo));
    }
}
