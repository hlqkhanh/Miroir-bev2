package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.*;
import java.util.List;

public interface AccountMaintenanceRepository {
    List<String> shopsForOwner(String ownerId);

    List<MediaAsset> catalogMedia(List<String> shopIds);

    void removeCatalog(List<String> shopIds);

    void closeShop(AccountClosure.ClosedShop shop);

    void removeAccount(AccountClosure closure);
}
