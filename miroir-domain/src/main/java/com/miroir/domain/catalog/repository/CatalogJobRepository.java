package com.miroir.domain.catalog.repository;

import com.miroir.domain.catalog.model.CatalogJob;
import java.util.Optional;

public interface CatalogJobRepository {
    Optional<CatalogJob> find(CatalogJob.Kind kind, String id);

    void save(CatalogJob job);
}
