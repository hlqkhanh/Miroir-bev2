package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.domain.identity.model.CustomerBatchDeletion;
import com.miroir.domain.identity.repository.CustomerAdministrationRepository;
import java.util.*;

public final class MongoCustomerAdministrationRepository
        implements CustomerAdministrationRepository {
    private final Store store;

    public MongoCustomerAdministrationRepository(Store store) {
        this.store = store;
    }

    public List<CustomerBatchDeletion.Customer> select(CustomerBatchDeletion selection) {
        var or = new ArrayList<Map<String, Object>>();
        if (!selection.ids().isEmpty()) or.add(m("id", m("$in", selection.ids())));
        if (!selection.emails().isEmpty()) or.add(m("email", m("$in", selection.emails())));
        return store.find("users", m("$or", or), m(), 0, 0).stream()
                .map(
                        u ->
                                new CustomerBatchDeletion.Customer(
                                        text(u, "id"),
                                        u.get("name") == null ? null : text(u, "name"),
                                        u.get("email") == null ? null : text(u, "email"),
                                        u.containsKey("name"),
                                        u.containsKey("email")))
                .toList();
    }

    public long delete(List<String> ids) {
        long count = store.delete("users", m("id", m("$in", ids)), true);
        for (String c : List.of("shop_events", "user_addresses", "carts"))
            store.delete(c, m("userId", m("$in", ids)), true);
        return count;
    }

    public long remaining() {
        return store.count("users", m());
    }
}
