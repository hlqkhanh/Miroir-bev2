package com.miroir.domain.shipping;

import java.time.Instant;

public interface AddressBookRepository {
    AddressBook find(String userId);

    void serialize(String userId, Instant now);

    void clearDefaults(String userId, Instant now);

    void selectDefault(String userId, String addressId, Instant now);

    void remove(String userId, String addressId);
}
