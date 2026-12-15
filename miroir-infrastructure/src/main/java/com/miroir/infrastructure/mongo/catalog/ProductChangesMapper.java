package com.miroir.infrastructure.mongo.catalog;

import com.miroir.application.catalog.model.ProductChanges;
import com.miroir.domain.shared.Change;
import java.util.*;

/** Persistence encoding only; never validates or reconstructs an HTTP command. */
public final class ProductChangesMapper {
    private ProductChangesMapper() {}

    private static void write(Map<String, Object> out, String name, Change<?> change) {
        if (change.specified()) out.put(name, change.value());
    }

    public static Map<String, Object> document(ProductChanges changes) {
        var out = new LinkedHashMap<String, Object>();
        write(out, "name", changes.name());
        write(out, "category", changes.category());
        write(out, "description", changes.description());
        write(out, "material", changes.material());
        write(out, "gender", changes.gender());
        write(out, "availability", changes.availability());
        write(out, "fitType", changes.fitType());
        write(out, "fitCategory", changes.fitCategory());
        write(out, "fitIntent", changes.fitIntent());
        write(out, "imageUrl", changes.imageUrl());
        write(out, "imagePublicId", changes.imagePublicId());
        write(out, "colors", changes.colors());
        write(out, "sizes", changes.sizes());
        write(out, "styleTags", changes.styleTags());
        write(out, "occasionTags", changes.occasionTags());
        write(out, "price", changes.price());
        write(out, "status", changes.status());
        if (changes.variants().specified())
            out.put(
                    "variants",
                    changes.variants().value().stream()
                            .map(
                                    v -> {
                                        var row = new LinkedHashMap<String, Object>();
                                        row.put("id", v.id());
                                        row.put("sku", v.sku());
                                        row.put("color", v.color());
                                        row.put("size", v.size());
                                        row.put("stockQuantity", v.stockQuantity());
                                        row.put("active", v.active());
                                        write(row, "costPrice", v.costPrice());
                                        var m = v.measurements();
                                        var measures = new LinkedHashMap<String, Object>();
                                        if (m.chest() != null) measures.put("chest", m.chest());
                                        if (m.waist() != null) measures.put("waist", m.waist());
                                        if (m.hips() != null) measures.put("hips", m.hips());
                                        if (m.shoulder() != null)
                                            measures.put("shoulder", m.shoulder());
                                        if (m.length() != null) measures.put("length", m.length());
                                        if (m.sleeveLength() != null)
                                            measures.put("sleeveLength", m.sleeveLength());
                                        if (m.inseam() != null) measures.put("inseam", m.inseam());
                                        if (m.outseam() != null)
                                            measures.put("outseam", m.outseam());
                                        if (!measures.isEmpty())
                                            row.put("fitMeasurements", measures);
                                        return row;
                                    })
                            .toList());
        return out;
    }
}
