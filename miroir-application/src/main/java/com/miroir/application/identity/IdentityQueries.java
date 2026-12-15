package com.miroir.application.identity;

import com.miroir.application.identity.model.AccountSnapshot;

import java.util.*;

public interface IdentityQueries {
    record ShopRef(String id, String ownerId, String status) {}

    Optional<AccountSnapshot> account(String role, String id);

    Optional<ShopRef> shopForOwner(String ownerId);

    Map<String, Object> publicAccount(String role, String id);

    Map<String, Object> ownerShopPresentation(String ownerId);
}
