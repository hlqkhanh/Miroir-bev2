package com.miroir.config;

import com.miroir.application.catalog.*;
import com.miroir.application.media.MediaPort;
import com.miroir.application.reporting.*;
import com.miroir.application.shared.*;
import com.miroir.application.styling.AiGateway;

import org.springframework.context.annotation.*;

@Configuration
public class CatalogJobsConfig {

    @Bean(destroyMethod = "close")
    public com.miroir.infrastructure.shared.JdkTaskExecutor backgroundTasks() {
        return new com.miroir.infrastructure.shared.JdkTaskExecutor();
    }

    @Bean
    public AiUpdateWorkPort aiUpdateWork(org.springframework.data.mongodb.core.MongoTemplate mongo) {
        return new com.miroir.infrastructure.catalog.MongoAiUpdateWorkAdapter(mongo);
    }

    @Bean
    public WorkbookPort workbooks() {
        return new com.miroir.infrastructure.catalog.PoiWorkbookAdapter();
    }

    @Bean
    public AiUpdateSupport aiUpdates(
            Store s,
            AiGateway a,
            TaskExecutorPort t,
            ProductEmbeddingPort embeddings,
            CatalogJobCommands jobs, AiUpdateWorkPort work, org.springframework.core.env.Environment env) {
        return new AiUpdateSupport(s, a, t, embeddings, jobs, work,
                env.getProperty("CATALOG_JOBS_EXTERNAL", Boolean.class, false));
    }

    @Bean
    public ProductImportSupport productImports(
            Store s,
            WorkbookPort w,
            MediaPort m,
            CatalogSupport c,
            com.miroir.domain.catalog.repository.ProductRepository products,
            ProductDetailsPort details,
            ProductEmbeddingPort embeddings,
            CatalogJobCommands jobs,
            com.miroir.application.catalog.usecase.SaveProductUseCase
                    transactionalSaveProductUseCase,
            com.miroir.application.catalog.ImportProductRowUseCase importProductRowUseCase) {
        return new ProductImportSupport(
                s,
                w,
                m,
                c,
                embeddings,
                jobs,
                transactionalSaveProductUseCase,
                importProductRowUseCase);
    }

    @Bean
    public AdminWorkbookSupport adminWorkbooks(Store s, WorkbookPort w, AdminSupport a) {
        return new AdminWorkbookSupport(s, w, a);
    }
}
