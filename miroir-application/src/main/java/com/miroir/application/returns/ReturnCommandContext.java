package com.miroir.application.returns;

import com.miroir.application.shared.*;
import com.miroir.domain.inventory.*;
import com.miroir.domain.returns.model.ReturnRequest;
import com.miroir.domain.returns.repository.ReturnRepository;

import java.util.function.Consumer;

public class ReturnCommandContext {

    private final ReturnRepository returns;

    private final InventoryRepository inventory;

    private final ReturnAccessPort access;

    public ReturnCommandContext(
            ReturnRepository returns, InventoryRepository inventory, ReturnAccessPort access) {
        this.returns = returns;
        this.inventory = inventory;
        this.access = access;
    }

    private ReturnRequest execute(
            String id, Consumer<ReturnRequest> authorize, Consumer<ReturnRequest> action) {
        return DomainFailures.translate(
                () -> {
                    var request =
                            returns.findById(id)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Return request was not found."));
                    authorize.accept(request);
                    action.accept(request);
                    returns.save(request);
                    if (request.needsRestock())
                        for (var item : request.original().lines())
                            inventory.restore(
                                    new StockReservation(
                                            item.productId(),
                                            item.variantId(),
                                            item.quantity(),
                                            ""),
                                    request.restockedAt());
                    return request;
                });
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public ReturnRequest customer(String id, String user, Consumer<ReturnRequest> action) {
        return execute(id, r -> r.requireCustomer(user), action);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public ReturnRequest owner(String id, String owner, Consumer<ReturnRequest> action) {
        return execute(id, r -> r.requireShop(access.shopIdForOwner(owner)), action);
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public ReturnRequest admin(String id, String admin, Consumer<ReturnRequest> action) {
        return execute(
                id,
                r ->
                        ApiFailure.require(
                                access.activeAdmin(admin), 403, "Admin access is required."),
                action);
    }
}
