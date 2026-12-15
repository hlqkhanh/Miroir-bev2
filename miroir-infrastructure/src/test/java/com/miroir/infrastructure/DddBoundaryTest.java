package com.miroir.infrastructure;

import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.Modifier;
import java.util.*;
import org.junit.jupiter.api.Test;

class DddBoundaryTest {
    @Test
    void normalizedInputModelsExposeNamedTypedState() {
        for (var type :
                List.of(
                        com.miroir.application.catalog.model.ProductChanges.class,
                        com.miroir.application.catalog.model.ProductChanges.Variant.class,
                        com.miroir.application.identity.model.ProfileChanges.class,
                        com.miroir.application.identity.model.ShopAttributes.class,
                        com.miroir.application.shipping.model.NormalizedAddress.class,
                        com.miroir.application.shipping.model.LocationSelection.class,
                        com.miroir.application.shipping.model.ResolvedLocation.class,
                        com.miroir.application.shipping.model.CarrierRateQuery.class,
                        com.miroir.domain.styling.FitModels.Profile.class,
                        com.miroir.domain.styling.FitModels.Product.class,
                        com.miroir.domain.styling.FitModels.Recommendation.class)) {
            assertTrue(type.isRecord(), type.getName());
            for (var field : type.getRecordComponents()) {
                assertFalse(
                        Map.class.isAssignableFrom(field.getType()),
                        type.getName() + "." + field.getName());
                assertFalse(
                        field.getGenericType().getTypeName().contains("java.lang.Object"),
                        type.getName() + "." + field.getName());
            }
        }
    }

    @Test
    void queryPortCannotExposeDocumentWritesOrTransactions() {
        for (var method : com.miroir.application.shared.ReadStore.class.getMethods()) {
            assertFalse(
                    java.util.Set.of("insert", "update", "delete", "transaction")
                            .contains(method.getName()));
        }
    }

    @Test
    void businessModelsDoNotHideTheirStateInsideGenericDocuments() {
        var roots =
                List.of(
                        com.miroir.domain.commerce.model.Order.class,
                        com.miroir.domain.commerce.model.Cart.class,
                        com.miroir.domain.commerce.model.OrderDraft.class,
                        com.miroir.domain.billing.model.ShopSubscription.class,
                        com.miroir.domain.billing.model.BillingCycle.class,
                        com.miroir.domain.billing.model.BillingInvoice.class,
                        com.miroir.domain.billing.model.TryOnBillingTask.class,
                        com.miroir.domain.billing.model.CommissionAccount.class,
                        com.miroir.domain.inventory.InventoryItem.class);
        var classes = new ArrayList<Class<?>>();
        for (var root : roots) {
            classes.add(root);
            classes.addAll(List.of(root.getDeclaredClasses()));
        }
        for (var root :
                List.of(
                        com.miroir.domain.identity.model.AccountClosure.class,
                        com.miroir.domain.identity.model.MediaDeletionJob.class,
                        com.miroir.domain.billing.model.LegacySubscription.class,
                        com.miroir.domain.billing.model.RefundBillingSync.class,
                        com.miroir.domain.commerce.model.TransferOverdueNotice.class,
                        com.miroir.domain.reporting.StrategyReportSchedule.class,
                        com.miroir.domain.identity.model.ResetChallenge.class,
                        com.miroir.domain.identity.model.Favorites.class,
                        com.miroir.domain.identity.model.CustomerBatchDeletion.class,
                        com.miroir.domain.billing.model.PaymentCheckout.class,
                        com.miroir.domain.billing.model.PlanConfiguration.class,
                        com.miroir.domain.shipping.AddressBook.class,
                        com.miroir.domain.shipping.CustomerAddress.class,
                        com.miroir.domain.shipping.ShippingConfiguration.class,
                        com.miroir.domain.catalog.model.CatalogJob.class,
                        com.miroir.domain.catalog.model.ProductReview.class,
                        com.miroir.domain.catalog.model.ReviewSummary.class,
                        com.miroir.domain.styling.FashionPreferenceFeedback.class,
                        com.miroir.domain.styling.FitFeedback.class,
                        com.miroir.domain.styling.FitObservation.class,
                        com.miroir.domain.notification.Notification.class,
                        com.miroir.domain.identity.model.Account.class,
                        com.miroir.domain.conversation.model.ChatMessage.class,
                        com.miroir.domain.conversation.model.Conversation.class,
                        com.miroir.domain.catalog.model.Product.class,
                        com.miroir.domain.identity.model.Shop.class,
                        com.miroir.domain.returns.model.Dispute.class,
                        com.miroir.domain.returns.model.ReturnRequest.class)) {
            classes.add(root);
            classes.addAll(List.of(root.getDeclaredClasses()));
        }
        for (var model : classes)
            for (var field : model.getDeclaredFields())
                if (!Modifier.isStatic(field.getModifiers())) {
                    assertNotEquals(
                            Object.class, field.getType(), model.getName() + "." + field.getName());
                    assertFalse(
                            Map.class.isAssignableFrom(field.getType()),
                            model.getName() + "." + field.getName());
                    assertFalse(
                            field.getGenericType().getTypeName().contains("java.lang.Object"),
                            model.getName() + "." + field.getName());
                }
    }

    @Test
    void domainRepositoriesExposeTypedContractsWithoutPersistenceOrHttpTypes() {
        var repositories =
                List.of(
                        com.miroir.domain.commerce.repository.OrderRepository.class,
                        com.miroir.domain.commerce.repository.CartRepository.class,
                        com.miroir.domain.inventory.InventoryRepository.class,
                        com.miroir.domain.billing.repository.BillingCycleRepository.class,
                        com.miroir.domain.billing.repository.BillingInvoiceRepository.class,
                        com.miroir.domain.billing.repository.TryOnTaskRepository.class,
                        com.miroir.domain.billing.repository.BillingLedgerRepository.class,
                        com.miroir.domain.billing.repository.SubscriptionRepository.class);
        var all = new ArrayList<Class<?>>(repositories);
        all.addAll(
                List.of(
                        com.miroir.domain.identity.repository.AccountMaintenanceRepository.class,
                        com.miroir.domain.identity.repository.MediaDeletionRepository.class,
                        com.miroir.domain.billing.repository.LegacySubscriptionRepository.class,
                        com.miroir.domain.identity.repository.ResetChallengeRepository.class,
                        com.miroir.domain.identity.repository.FavoritesRepository.class,
                        com.miroir.domain.identity.repository.CustomerAdministrationRepository
                                .class,
                        com.miroir.domain.billing.repository.PaymentCheckoutRepository.class,
                        com.miroir.domain.billing.repository.PlanConfigurationRepository.class,
                        com.miroir.domain.shipping.AddressBookRepository.class,
                        com.miroir.domain.shipping.ShippingConfigurationRepository.class,
                        com.miroir.domain.catalog.repository.CatalogJobRepository.class,
                        com.miroir.domain.catalog.repository.ProductReviewRepository.class,
                        com.miroir.domain.styling.FashionMemoryRepository.class,
                        com.miroir.domain.styling.FitFeedbackRepository.class,
                        com.miroir.domain.notification.NotificationRepository.class,
                        com.miroir.domain.identity.repository.AccountRepository.class,
                        com.miroir.domain.conversation.repository.ConversationRepository.class,
                        com.miroir.domain.catalog.repository.ProductRepository.class,
                        com.miroir.domain.identity.repository.ShopRepository.class,
                        com.miroir.domain.returns.repository.DisputeRepository.class,
                        com.miroir.domain.returns.repository.ReturnRepository.class));
        for (var repository : all)
            for (var method : repository.getDeclaredMethods()) {
                var signature = method.toGenericString();
                assertFalse(signature.contains("java.util.Map"), signature);
                assertFalse(signature.contains("org.bson"), signature);
                assertFalse(signature.contains("springframework"), signature);
                assertFalse(signature.contains("application.shared.Store"), signature);
            }
    }

    @Test
    void maintenanceUseCasesDoNotDependOnTheDocumentStore() {
        for (var type :
                List.of(
                        com.miroir.application.identity.usecase.DeleteShopOwnerAccountUseCase.class,
                        com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase.class,
                        com.miroir.application.identity.usecase
                                .ProcessAccountMediaDeletionJobsUseCase.class,
                        com.miroir.application.identity.usecase.SeedAdminUserUseCase.class,
                        com.miroir.application.billing.usecase.MigrateLegacySubscriptionUseCase
                                .class,
                        com.miroir.application.billing.usecase.ReconcileRefundBillingUseCase.class,
                        com.miroir.application.billing.usecase.RunBillingWorkerUseCase.class,
                        com.miroir.application.commerce.usecase.NotifyOverdueTransferUseCase.class,
                        com.miroir.application.reporting.usecase.RunStrategyReportsUseCase.class))
            for (var field : type.getDeclaredFields())
                assertNotEquals(
                        com.miroir.application.shared.Store.class,
                        field.getType(),
                        type.getName() + "." + field.getName());
    }
}
