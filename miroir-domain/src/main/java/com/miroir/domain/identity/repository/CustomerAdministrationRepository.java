package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.CustomerBatchDeletion;
import java.util.List;

public interface CustomerAdministrationRepository {
    List<CustomerBatchDeletion.Customer> select(CustomerBatchDeletion selection);

    long delete(List<String> ids);

    long remaining();
}
