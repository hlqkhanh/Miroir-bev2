package com.miroir.config;

import com.miroir.application.billing.usecase.RunBillingWorkerUseCase;
import com.miroir.application.catalog.usecase.ProcessCatalogCacheOutboxUseCase;
import com.miroir.application.commerce.OrderSupport;
import com.miroir.application.identity.usecase.ProcessAccountMediaDeletionJobsUseCase;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "WORKERS_ENABLED", havingValue = "true", matchIfMissing = true)
public class WorkerSchedule {
    private final OrderSupport orders;
    private final com.miroir.application.catalog.AiUpdateSupport aiUpdates;
    private final com.miroir.application.catalog.image.ProductImageService imageAi;
    private final ProcessCatalogCacheOutboxUseCase catalogOutbox;
    private final RunBillingWorkerUseCase billing;
    private final ProcessAccountMediaDeletionJobsUseCase media;
    private final com.miroir.application.reporting.ShopAdviceSupport advice;

    public WorkerSchedule(
            OrderSupport o,
            RunBillingWorkerUseCase b,
            ProcessAccountMediaDeletionJobsUseCase m,
            com.miroir.application.reporting.ShopAdviceSupport advice,
            com.miroir.application.catalog.AiUpdateSupport aiUpdates,
            com.miroir.application.catalog.image.ProductImageService imageAi,
            ProcessCatalogCacheOutboxUseCase catalogOutbox) {
        this.aiUpdates = aiUpdates;
        this.imageAi = imageAi;
        this.catalogOutbox = catalogOutbox;
        orders = o;
        billing = b;
        media = m;
        this.advice = advice;
    }

    private void run(String job, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("Worker {} failed", job, e);
        }
    }

    @Scheduled(initialDelay = 1500, fixedDelayString = "${CATALOG_OUTBOX_WORKER_INTERVAL_MS:1000}")
    public void catalogCacheOutbox() {
        run("catalog-cache-outbox", catalogOutbox::runPending);
    }

    @Scheduled(initialDelay = 2000, fixedDelayString = "${CATALOG_WORKER_INTERVAL_MS:5000}")
    public void catalog() {
        run("catalog-ai", aiUpdates::runPending);
    }

    @Scheduled(initialDelay = 7000, fixedDelayString = "${PRODUCT_IMAGE_WORKER_INTERVAL_MS:5000}")
    public void productImages() {
        run("product-image-ai", imageAi::runPending);
    }

    @Scheduled(
            initialDelayString = "${COMMERCE_WORKER_INTERVAL_MS:300000}",
            fixedDelayString = "${COMMERCE_WORKER_INTERVAL_MS:300000}")
    public void expire() {
        run("expire-orders", () -> orders.expire());
    }

    @Scheduled(initialDelay = 1000, fixedDelay = 300000)
    public void billing() {
        run("billing", billing::execute);
    }

    @Scheduled(initialDelay = 1000, fixedDelay = 300000)
    public void media() {
        run("account-media-deletions", media::execute);
    }

    @Scheduled(initialDelay = 1000, fixedDelay = 3600000)
    public void strategy() {
        run("strategy-reports", advice::runStrategyWorker);
    }
}
