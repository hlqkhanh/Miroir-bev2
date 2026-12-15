package com.miroir.application.catalog;

import com.miroir.domain.catalog.model.CatalogJob;
import java.util.Map;

public interface CatalogJobDetailsPort {
    void insert(CatalogJob job, Map<String, Object> details);

    void metadata(CatalogJob.Kind kind, String id, Map<String, Object> details);
}
