package com.miroir.config;

import com.miroir.application.shared.*;

import org.springframework.context.annotation.*;

@Configuration
public class ExtendedDomainConfig {

    @Bean
    public com.miroir.infrastructure.mongo.identity.MongoResetChallengeRepository resetChallenges(
            Store store) {
        return new com.miroir.infrastructure.mongo.identity.MongoResetChallengeRepository(store);
    }

    @Bean
    public com.miroir.infrastructure.mongo.billing.MongoPaymentCheckoutRepository paymentCheckouts(
            Store store, org.springframework.data.mongodb.core.MongoTemplate mongoTemplate) {
        return new com.miroir.infrastructure.mongo.billing.MongoPaymentCheckoutRepository(
                mongoTemplate);
    }

    @Bean
    public com.miroir.application.billing.PaymentCheckoutCommands paymentCheckoutCommands(
            com.miroir.domain.billing.repository.PaymentCheckoutRepository payments,
            com.miroir.application.billing.PaymentCheckoutDetailsPort details) {
        return new com.miroir.application.billing.PaymentCheckoutCommands(payments, details);
    }

    @Bean
    public com.miroir.infrastructure.mongo.shipping.MongoAddressBookRepository addressBooks(
            Store store) {
        return new com.miroir.infrastructure.mongo.shipping.MongoAddressBookRepository(store);
    }

    @Bean
    public com.miroir.application.shipping.AddressCommands addressCommands(
            com.miroir.domain.shipping.AddressBookRepository books,
            com.miroir.application.shipping.AddressDetailsPort details) {
        return new com.miroir.application.shipping.AddressCommands(books, details);
    }

    @Bean
    public com.miroir.infrastructure.mongo.identity.MongoFavoritesRepository favoritesRepository(
            Store store) {
        return new com.miroir.infrastructure.mongo.identity.MongoFavoritesRepository(store);
    }

    @Bean
    public com.miroir.infrastructure.mongo.shipping.MongoShippingConfigurationRepository
            shippingConfigurations(Store store) {
        return new com.miroir.infrastructure.mongo.shipping.MongoShippingConfigurationRepository(
                store);
    }

    @Bean
    public com.miroir.application.shipping.usecase.SaveShippingConfigurationUseCase
            saveShippingConfiguration(
                    com.miroir.domain.shipping.ShippingConfigurationRepository configurations,
                    com.miroir.application.shipping.ShippingConfigurationDetailsPort details) {
        return new com.miroir.application.shipping.usecase.SaveShippingConfigurationUseCase(
                configurations, details);
    }

    @Bean
    public com.miroir.domain.billing.repository.PlanConfigurationRepository planConfigurations(
            Store store) {
        return new com.miroir.infrastructure.mongo.billing.MongoPlanConfigurationRepository(store);
    }

    @Bean
    public com.miroir.domain.identity.repository.CustomerAdministrationRepository
            customerAdministration(Store store) {
        return new com.miroir.infrastructure.mongo.identity.MongoCustomerAdministrationRepository(
                store);
    }

    @Bean
    public com.miroir.infrastructure.mongo.catalog.MongoCatalogJobRepository catalogJobRepository(
            Store store) {
        return new com.miroir.infrastructure.mongo.catalog.MongoCatalogJobRepository(store);
    }

    @Bean
    public com.miroir.application.catalog.CatalogJobCommands catalogJobCommands(
            com.miroir.domain.catalog.repository.CatalogJobRepository jobs,
            com.miroir.application.catalog.CatalogJobDetailsPort details) {
        return new com.miroir.application.catalog.CatalogJobCommands(jobs, details);
    }

    @Bean
    public com.miroir.infrastructure.mongo.styling.MongoFeedbackRepository feedbackRepository(
            Store store,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.styling.MongoFeedbackRepository(
                store, catalogOutbox);
    }

    @Bean
    public com.miroir.application.catalog.usecase.SubmitProductReviewUseCase submitReview(
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.domain.catalog.repository.ProductReviewRepository reviews,
            com.miroir.application.styling.FeedbackDocumentsPort documents) {
        return new com.miroir.application.catalog.usecase.SubmitProductReviewUseCase(
                products, reviews, documents);
    }

    @Bean
    public com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase fashionFeedback(
            com.miroir.domain.styling.FashionMemoryRepository memories,
            com.miroir.application.styling.FeedbackDocumentsPort documents) {
        return new com.miroir.application.styling.usecase.RecordFashionFeedbackUseCase(
                memories, documents);
    }

    @Bean
    public com.miroir.application.styling.usecase.RecordFitFeedbackUseCase fitFeedback(
            com.miroir.domain.styling.FitFeedbackRepository feedback,
            com.miroir.application.styling.FeedbackDocumentsPort documents) {
        return new com.miroir.application.styling.usecase.RecordFitFeedbackUseCase(
                feedback, documents);
    }

    @Bean
    public com.miroir.application.commerce.OrderEvidencePort orderEvidence(
            org.springframework.data.mongodb.core.MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.commerce.MongoOrderEvidenceAdapter(mongo);
    }

    @Bean
    public com.miroir.application.reporting.AnalyticsProjectionPort analyticsProjections(
            Store store) {
        return new com.miroir.infrastructure.mongo.reporting.MongoAnalyticsProjectionAdapter(store);
    }
}
