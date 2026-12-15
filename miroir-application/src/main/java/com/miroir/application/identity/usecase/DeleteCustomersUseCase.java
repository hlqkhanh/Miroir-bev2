package com.miroir.application.identity.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.CustomerBatchDeletion;
import com.miroir.domain.identity.repository.CustomerAdministrationRepository;

import java.util.List;

public class DeleteCustomersUseCase {

    public record Result(
            long count, List<CustomerBatchDeletion.Customer> customers, long remaining) {}

    private final CustomerAdministrationRepository customers;

    public DeleteCustomersUseCase(CustomerAdministrationRepository customers) {
        this.customers = customers;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Result execute(List<String> ids, List<String> emails) {
        return DomainFailures.translate(
                () -> {
                    var matches = customers.select(new CustomerBatchDeletion(ids, emails));
                    CustomerBatchDeletion.requireMatches(matches);
                    long count =
                            customers.delete(
                                    matches.stream()
                                            .map(CustomerBatchDeletion.Customer::id)
                                            .toList());
                    return new Result(count, matches, customers.remaining());
                });
    }
}
