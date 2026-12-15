package com.miroir.application.identity.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.AccountClosure;
import com.miroir.domain.identity.repository.AccountMaintenanceRepository;

public class DeleteCustomerAccountUseCase {

    private final AccountMaintenanceRepository accounts;

    public DeleteCustomerAccountUseCase(AccountMaintenanceRepository accounts) {
        this.accounts = accounts;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id) {
        DomainFailures.translate(
                () -> {
                    accounts.removeAccount(new AccountClosure(id, "user", ""));
                    return null;
                });
    }
}
