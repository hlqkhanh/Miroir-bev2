package com.miroir.config;

import com.miroir.application.identity.*;
import com.miroir.application.shared.*;
import com.miroir.controller.shared.*;
import com.miroir.infrastructure.json.*;
import com.miroir.infrastructure.mongo.*;
import com.miroir.infrastructure.security.*;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.mongodb.MongoMetricsCommandListener;
import io.micrometer.core.instrument.binder.mongodb.MongoMetricsConnectionPoolListener;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class RuntimeConfig {

    @Bean(destroyMethod = "close")
    public MongoStore store(
        Environment e,
        MeterRegistry metrics,
        org.springframework.beans.factory.ObjectProvider<com.miroir.infrastructure.catalog.cache.CatalogCacheInvalidationListener> cacheInvalidation
    ) {
        String uri = e.getProperty("MONGODB_URI"), db = e.getProperty("MONGODB_DB_NAME");
        if ("test".equals(e.getProperty("MIROIR_PROFILE"))
                && (uri == null
                        || !(uri.startsWith("mongodb://127.0.0.1:")
                                || uri.startsWith("mongodb://localhost:"))
                        || db == null
                        || !db.startsWith("miroir_")))
            throw new IllegalStateException(
                    "Test profile requires an explicit local test database");
        return new MongoStore(
            uri,
            db,
            settings -> {
                settings.addCommandListener(new MongoMetricsCommandListener(metrics));
                cacheInvalidation.ifAvailable(settings::addCommandListener);
                settings.applyToConnectionPoolSettings(pool -> pool.addConnectionPoolListener(
                    new MongoMetricsConnectionPoolListener(metrics)
                ));
            }
        );
    }

    @Bean
    public SecurityPort security(Environment e) {
        return new JwtSecurityAdapter(
                e.getProperty("JWT_SECRET"),
                e.getProperty("ADMIN_JWT_SECRET"),
                duration(e.getProperty("JWT_EXPIRES_IN", "7d")),
                duration(
                        e.getProperty(
                                "ADMIN_JWT_EXPIRES_IN", e.getProperty("JWT_EXPIRES_IN", "7d"))));
    }

    static long duration(String input) {
        return JwtLifetime.seconds(input);
    }

    @Bean
    public com.miroir.application.catalog.CatalogSupport catalog(Store store) {
        return new com.miroir.application.catalog.CatalogSupport(store);
    }

    @Bean
    public IdentitySupport identity(
            Store store,
            SecurityPort security,
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.application.identity.AccountProfilePort profiles,
            com.miroir.application.identity.usecase.RegisterAccountUseCase
                    transactionalRegisterAccountUseCase,
            com.miroir.application.identity.usecase.UpdateAccountProfileUseCase
                    transactionalUpdateAccountProfileUseCase,
            com.miroir.application.identity.IdentityQueries identityQueries) {
        return new IdentitySupport(
                identityQueries,
                security,
                accounts,
                transactionalRegisterAccountUseCase,
                transactionalUpdateAccountProfileUseCase);
    }

    @Bean
    public com.miroir.application.shipping.LocationsPort locations(JsonPort json) {
        return new com.miroir.infrastructure.shipping.StaticLocationsAdapter(json);
    }

    @Bean
    public com.miroir.application.shipping.AddressSupport addresses(
            Store store,
            com.miroir.application.shipping.LocationsPort locations,
            com.miroir.application.shipping.AddressCommands commands) {
        return new com.miroir.application.shipping.AddressSupport(store, locations, commands);
    }

    @Bean
    public com.miroir.application.shipping.ShippingPort shipping(
            Store store,
            com.miroir.application.shipping.ShippingConfigSupport c,
            com.miroir.application.shipping.CarrierPort p) {
        return new com.miroir.application.shipping.DefaultShippingSupport(store, c, p);
    }

    @Bean
    public com.miroir.application.commerce.CartSupport carts(
            Store store,
            com.miroir.application.catalog.CatalogSupport catalog,
            com.miroir.domain.commerce.repository.CartRepository carts,
            com.miroir.domain.inventory.InventoryRepository stock,
            com.miroir.application.commerce.usecase.AddCartItemUseCase
                    transactionalAddCartItemUseCase,
            com.miroir.application.commerce.usecase.ChangeCartItemUseCase
                    transactionalChangeCartItemUseCase,
            com.miroir.application.commerce.CartReadPort cartReads) {
        return new com.miroir.application.commerce.CartSupport(
                cartReads,
                carts,
                transactionalAddCartItemUseCase,
                transactionalChangeCartItemUseCase);
    }

    @Bean
    public com.miroir.application.notification.NotificationSupport notifications(Store store) {
        return new com.miroir.application.notification.NotificationSupport(
                new com.miroir.infrastructure.mongo.notification.MongoNotificationRepository(store),
                new com.miroir.infrastructure.mongo.notification.MongoNotificationRepository(
                        store));
    }

    @Bean
    public com.miroir.application.commerce.usecase.CheckoutUseCase checkout(
            com.miroir.application.commerce.CartSupport carts,
            com.miroir.application.shipping.AddressSupport addresses,
            com.miroir.application.shipping.ShippingPort shipping,
            com.miroir.application.notification.NotificationSupport notifications,
            com.miroir.domain.inventory.InventoryRepository stock,
            com.miroir.domain.commerce.repository.CartRepository cartRepository,
            com.miroir.application.commerce.OrderCreationPort orderCreation,
            com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter persistence,
            com.miroir.application.identity.WelcomeOfferPort offers) {
        return new com.miroir.application.commerce.usecase.CheckoutUseCase(
                carts,
                addresses,
                shipping,
                notifications,
                stock,
                cartRepository,
                orderCreation,
                persistence,
                persistence,
                persistence,
                offers);
    }

    @Bean
    public com.miroir.application.commerce.OrderSupport orders(
            IdentitySupport identity,
            com.miroir.application.notification.NotificationSupport notifications,
            com.miroir.application.commerce.OrderCommandContext commands,
            com.miroir.application.commerce.OrderViewPort views,
            com.miroir.application.commerce.OrderMaintenancePort maintenance,
            com.miroir.application.commerce.OrderEvidencePort evidence,
            com.miroir.application.commerce.usecase.NotifyOverdueTransferUseCase
                    transactionalNotifyOverdueTransferUseCase,
            com.miroir.application.commerce.ExpireAndNotifyOrderUseCase
                    expireAndNotifyOrderUseCase) {
        return new com.miroir.application.commerce.OrderSupport(
                identity,
                notifications,
                commands,
                views,
                maintenance,
                evidence,
                transactionalNotifyOverdueTransferUseCase,
                expireAndNotifyOrderUseCase);
    }

    @Bean
    public com.miroir.application.catalog.ProductSupport products(
            com.miroir.application.catalog.ProductManagementQueries queries,
            com.miroir.application.catalog.CatalogSupport catalog,
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.application.catalog.ProductDetailsPort details,
            com.miroir.application.catalog.usecase.ClearProductFieldUseCase
                    transactionalClearProductFieldUseCase,
            com.miroir.application.catalog.usecase.SaveProductUseCase
                    transactionalSaveProductUseCase,
            com.miroir.application.catalog.usecase.ChangeProductStatusUseCase
                    transactionalChangeProductStatusUseCase,
            com.miroir.application.catalog.usecase.DeleteProductUseCase
                    transactionalDeleteProductUseCase) {
        return new com.miroir.application.catalog.ProductSupport(
                queries,
                catalog,
                transactionalClearProductFieldUseCase,
                transactionalSaveProductUseCase,
                transactionalChangeProductStatusUseCase,
                transactionalDeleteProductUseCase);
    }

    @Bean
    public com.miroir.application.media.MediaPort media(Environment e) {
        String testImage =
                "test".equals(e.getProperty("MIROIR_PROFILE"))
                        ? e.getProperty("MIROIR_TEST_IMAGE_URL")
                        : null;
        return new com.miroir.infrastructure.media.CloudinaryAdapter(
                com.miroir.domain.shared.Values.m(
                        "cloud_name",
                        e.getProperty("CLOUDINARY_CLOUD_NAME", ""),
                        "api_key",
                        e.getProperty("CLOUDINARY_API_KEY", ""),
                        "api_secret",
                        e.getProperty("CLOUDINARY_API_SECRET", "")),
                e.getProperty("CLOUDINARY_FOLDER", "miroir"),
                testImage);
    }

    @Bean
    public HttpPort http(JsonPort json) {
        return new com.miroir.infrastructure.http.JdkHttpAdapter(json);
    }

    @Bean
    public ResetMailPort mail(HttpPort http, JsonPort json, Environment e) {
        boolean dockerFixture = "docker-fixture".equals(e.getProperty("MIROIR_PROFILE"))
                && e.getProperty("MONGODB_URI", "").startsWith("mongodb://host.docker.internal:27029/")
                && e.getProperty("MONGODB_DB_NAME", "").endsWith("_java");
        java.nio.file.Path mailbox =
                ("test".equals(e.getProperty("MIROIR_PROFILE")) || dockerFixture)
                        ? java.nio.file.Path.of(
                                e.getProperty("MIROIR_TEST_MAILBOX", "work/mailbox.json"))
                        : null;
        return new com.miroir.infrastructure.mail.ResendMailAdapter(
                http,
                json,
                e.getProperty("RESEND_API_KEY"),
                e.getProperty("EMAIL_FROM", "MIROIR Official <noreply@miroir.id.vn>"),
                mailbox);
    }

    @Bean
    public PasswordResetSupport reset(PasswordResetCommands commands) {
        return new PasswordResetSupport(commands);
    }

    @Bean
    public com.miroir.application.returns.ReturnSupport returns(
            com.miroir.application.returns.ReturnQueries queries,
            IdentitySupport identity,
            com.miroir.application.notification.NotificationSupport notifications,
            com.miroir.application.returns.ReturnCommandContext commands,
            com.miroir.application.returns.ReturnDetailsPort details,
            com.miroir.application.returns.DisputeCommandContext disputeCommands,
            com.miroir.application.commerce.OrderEvidencePort evidence,
            com.miroir.application.returns.usecase.CreateReturnUseCase
                    transactionalCreateReturnUseCase,
            com.miroir.application.returns.usecase.CreateDisputeUseCase
                    transactionalCreateDisputeUseCase) {
        return new com.miroir.application.returns.ReturnSupport(
                queries,
                identity,
                notifications,
                commands,
                details,
                disputeCommands,
                evidence,
                transactionalCreateReturnUseCase,
                transactionalCreateDisputeUseCase);
    }

    @Bean
    public com.miroir.application.billing.BillingSupport billing(
            Store s,
            com.miroir.application.notification.NotificationSupport n,
            com.miroir.application.billing.BillingCommands commands,
            com.miroir.application.billing.BillingQueries billingQueries) {
        return new com.miroir.application.billing.BillingSupport(n, commands, billingQueries);
    }

    @Bean
    public com.miroir.application.returns.DisputeSupport disputes(
            com.miroir.application.returns.DisputeQueries queries,
            IdentitySupport i,
            com.miroir.application.notification.NotificationSupport n,
            com.miroir.application.returns.DisputeCommandContext commands,
            com.miroir.application.returns.usecase.CreateDisputeUseCase
                    transactionalCreateDisputeUseCase) {
        return new com.miroir.application.returns.DisputeSupport(
                queries, i, n, commands, transactionalCreateDisputeUseCase);
    }

    @Bean(destroyMethod = "close")
    public com.miroir.infrastructure.billing.PayOsAdapter paymentGateway(Environment e) {
        return new com.miroir.infrastructure.billing.PayOsAdapter(
                e.getProperty("PAYOS_CLIENT_ID"),
                e.getProperty("PAYOS_API_KEY"),
                e.getProperty("PAYOS_CHECKSUM_KEY"));
    }

    @Bean
    public com.miroir.application.billing.PaymentSupport payments(
            Store s,
            com.miroir.application.billing.BillingSupport b,
            com.miroir.application.billing.PaymentGateway g,
            Environment e,
            com.miroir.application.billing.PaymentCheckoutCommands commands,
            com.miroir.application.billing.ActivateInvoicePaymentUseCase
                    activateInvoicePaymentUseCase,
            com.miroir.application.billing.PaymentQueries paymentQueries) {
        return new com.miroir.application.billing.PaymentSupport(
                paymentQueries,
                b,
                g,
                e.getProperty("PAYMENT_RETURN_URL", "http://localhost:5173/payment/success"),
                e.getProperty("PAYMENT_CANCEL_URL", "http://localhost:5173/payment/cancel"),
                commands,
                activateInvoicePaymentUseCase);
    }

    @Bean
    public ShopSupport shops(
            com.miroir.application.identity.ShopQueries queries,
            com.miroir.domain.identity.repository.ShopRepository shops,
            com.miroir.application.identity.ShopDetailsPort details,
            com.miroir.application.identity.usecase.CreateShopUseCase
                    transactionalCreateShopUseCase,
            com.miroir.application.identity.usecase.UpdateShopUseCase
                    transactionalUpdateShopUseCase) {
        return new ShopSupport(
                shops, queries, transactionalCreateShopUseCase, transactionalUpdateShopUseCase);
    }

    @Bean
    public FavoriteSupport favorites(
            Store s,
            com.miroir.application.catalog.CatalogSupport c,
            com.miroir.domain.identity.repository.AccountMaintenanceRepository accounts,
            com.miroir.domain.identity.repository.FavoritesRepository favorites,
            com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase
                    transactionalDeleteCustomerAccountUseCase) {
        return new FavoriteSupport(s, c, favorites, transactionalDeleteCustomerAccountUseCase);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    public com.miroir.infrastructure.conversation.SocketIoAdapter realtime(
            IdentitySupport i, JsonPort j, Environment e) {
        return new com.miroir.infrastructure.conversation.SocketIoAdapter(
                i,
                j,
                e.getProperty("SOCKET_HOST", "127.0.0.1"),
                Integer.parseInt(e.getProperty("SOCKET_PORT", "5002")),
                Boolean.parseBoolean(e.getProperty("SOCKET_ENABLED", "true")),
                e.getProperty("FRONTEND_URL", ""));
    }

    @Bean
    public com.miroir.application.conversation.ChatSupport chat(
            Store s,
            IdentitySupport i,
            JsonPort j,
            com.miroir.application.media.MediaPort m,
            com.miroir.application.conversation.RealtimePort r,
            com.miroir.domain.conversation.repository.ConversationRepository conversations,
            com.miroir.application.conversation.ChatMessagePort messages,
            com.miroir.application.conversation.ConversationOpeningPort openings,
            com.miroir.application.conversation.usecase.SendChatMessageUseCase
                    transactionalSendChatMessageUseCase,
            com.miroir.application.conversation.usecase.ReadConversationUseCase
                    transactionalReadConversationUseCase) {
        return new com.miroir.application.conversation.ChatSupport(
                s,
                i,
                j,
                m,
                r,
                openings,
                transactionalSendChatMessageUseCase,
                transactionalReadConversationUseCase);
    }

    @Bean
    public com.miroir.application.catalog.PublicCatalogSupport publicCatalog(
            Store s,
            com.miroir.application.catalog.CatalogSupport c,
            com.miroir.application.catalog.usecase.SubmitProductReviewUseCase reviews) {
        return new com.miroir.application.catalog.PublicCatalogSupport(s, c, reviews);
    }

    @Bean
    public com.miroir.application.reporting.AdminSupport admin(
            Store s,
            com.miroir.application.catalog.CatalogSupport c,
            com.miroir.application.billing.BillingSupport b,
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.application.catalog.ProductDetailsPort productDetails,
            com.miroir.domain.identity.repository.ShopRepository shops,
            com.miroir.application.identity.ShopDetailsPort shopDetails,
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.domain.billing.repository.PlanConfigurationRepository plans,
            com.miroir.application.identity.usecase.ChangeOwnerAccountStatusUseCase
                    transactionalChangeOwnerAccountStatusUseCase,
            com.miroir.application.catalog.usecase.SaveProductUseCase
                    transactionalSaveProductUseCase,
            com.miroir.application.identity.usecase.SaveAdminShopUseCase
                    transactionalSaveAdminShopUseCase) {
        return new com.miroir.application.reporting.AdminSupport(
                s,
                c,
                b,
                plans,
                transactionalChangeOwnerAccountStatusUseCase,
                transactionalSaveProductUseCase,
                transactionalSaveAdminShopUseCase);
    }

    @Bean
    public com.miroir.application.shipping.ShippingConfigSupport shippingConfigs(
            Store s,
            IdentitySupport i,
            com.miroir.application.shipping.LocationsPort l,
            com.miroir.application.shipping.usecase.SaveShippingConfigurationUseCase command) {
        return new com.miroir.application.shipping.ShippingConfigSupport(s, i, l, command);
    }

    @Bean
    public com.miroir.application.shipping.CarrierPort carrier(HttpPort h, Environment e) {
        return new com.miroir.infrastructure.shipping.CarrierHttpAdapter(
                h, e.getProperty("SHIPPING_ENVIRONMENT", "SANDBOX"));
    }

    @Bean
    public com.miroir.application.media.BinaryHttpPort binary(JsonPort j) {
        return new com.miroir.infrastructure.http.JdkBinaryHttpAdapter(j);
    }

    @Bean
    public com.miroir.application.styling.TryOnGateway tryOnGateway(
            HttpPort h, com.miroir.application.media.BinaryHttpPort b, Environment e,
            com.miroir.infrastructure.resilience.AiCircuitBreakers circuits) {
        boolean test = "test".equals(e.getProperty("MIROIR_PROFILE"));
        return new com.miroir.infrastructure.styling.TryOnHttpAdapter(
                h,
                b,
                e.getProperty("TRYON_PROVIDER", "piapi"),
                e.getProperty("PIAPI_KEY"),
                e.getProperty("GENLOOK_API_KEY"),
                test
                        ? e.getProperty("MIROIR_TEST_PIAPI_URL", "https://api.piapi.ai/api/v1")
                        : "https://api.piapi.ai/api/v1",
                test
                        ? e.getProperty(
                                "MIROIR_TEST_GENLOOK_URL", "https://api.genlook.app/tryon/v1")
                        : "https://api.genlook.app/tryon/v1",
                circuits);
    }

    @Bean
    public com.miroir.application.styling.TryOnSupport tryOn(
            Store s,
            com.miroir.application.media.MediaPort m,
            com.miroir.application.media.BinaryHttpPort b,
            com.miroir.application.styling.TryOnGateway g,
            com.miroir.application.catalog.CatalogSupport c,
            com.miroir.application.billing.BillingSupport billing,
            com.miroir.application.styling.TryOnTaskOutcomePort outcomes,
            com.miroir.application.reporting.AnalyticsProjectionPort projections) {
        return new com.miroir.application.styling.TryOnSupport(
                s, m, b, g, c, billing, outcomes, projections);
    }

    @Bean
    public com.miroir.application.styling.FitSupport fit(
            Store s, com.miroir.application.styling.usecase.RecordFitFeedbackUseCase feedback) {
        return new com.miroir.application.styling.FitSupport(s, feedback);
    }

    @Bean
    public com.miroir.application.billing.usecase.RunBillingWorkerUseCase billingWorker(
            com.miroir.application.billing.BillingMaintenancePort queue,
            com.miroir.application.billing.BillingSupport b,
            com.miroir.application.styling.TryOnSupport t,
            com.miroir.application.notification.NotificationSupport n,
            com.miroir.application.billing.usecase.ReconcileRefundBillingUseCase
                    transactionalReconcileRefundBillingUseCase,
            com.miroir.application.billing.usecase.BillingMaintenanceTransactions
                    billingMaintenanceTransactions) {
        return new com.miroir.application.billing.usecase.RunBillingWorkerUseCase(
                queue,
                b,
                t,
                n,
                transactionalReconcileRefundBillingUseCase,
                billingMaintenanceTransactions);
    }

    @Bean
    public com.miroir.application.shipping.CreateShippingOrderSupport shippingOrders(
            com.miroir.application.shipping.ShippingConfigSupport c,
            com.miroir.application.shipping.CarrierPort p) {
        return new com.miroir.application.shipping.CreateShippingOrderSupport(c, p);
    }

    @Bean
    public com.miroir.application.commerce.OrderEffects orderEffects(
            com.miroir.application.billing.BillingSupport b,
            com.miroir.application.shipping.CreateShippingOrderSupport s) {
        return new com.miroir.application.commerce.OrderEffects(b, s);
    }

    @Bean
    public com.miroir.application.identity.usecase.DeleteShopOwnerAccountUseCase deleteOwner(
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance,
            com.miroir.domain.identity.repository.MediaDeletionRepository media,
            SecurityPort p,
            com.miroir.application.conversation.RealtimePort r,
            com.miroir.application.identity.usecase.CloseShopOwnerAccountUseCase
                    closeShopOwnerAccountUseCase) {
        return new com.miroir.application.identity.usecase.DeleteShopOwnerAccountUseCase(
                accounts, maintenance, media, p, r, closeShopOwnerAccountUseCase);
    }

    @Bean
    public com.miroir.application.identity.usecase.ProcessAccountMediaDeletionJobsUseCase
            mediaCleanup(
                    com.miroir.domain.identity.repository.MediaDeletionRepository jobs,
                    com.miroir.application.media.MediaPort m) {
        return new com.miroir.application.identity.usecase.ProcessAccountMediaDeletionJobsUseCase(
                jobs, m);
    }

    @Bean
    public JsonPort json() {
        return new JacksonJsonAdapter();
    }

    @Bean
    public com.miroir.controller.shared.response.ResponseMapper responses() {
        return new com.miroir.controller.shared.response.ResponseMapper();
    }

    @Bean
    public WebMvcConfigurer cors(Environment e) {
        return new WebMvcConfigurer() {

            public void addCorsMappings(CorsRegistry r) {
                String configured = e.getProperty("FRONTEND_URL", "");
                var origins =
                        new java.util.ArrayList<>(
                                java.util.List.of(
                                        "http://localhost:*",
                                        "http://127.0.0.1:*",
                                        "https://localhost:*",
                                        "https://127.0.0.1:*"));
                if (!configured.isBlank()) origins.add(configured);
                try {
                    var uri = java.net.URI.create(configured);
                    if ("https".equals(uri.getScheme()) && uri.getHost().endsWith(".vercel.app"))
                        origins.add(
                                "https://"
                                        + uri.getHost().substring(0, uri.getHost().length() - 11)
                                        + "-*.vercel.app");
                } catch (RuntimeException ignored) {
                }
                r.addMapping("/**")
                        .allowedOriginPatterns(origins.toArray(String[]::new))
                        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                        .allowedHeaders("*");
            }
        };
    }
}
