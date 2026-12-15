package com.miroir.application.reporting;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.WorkbookPort;
import com.miroir.application.shared.*;
import com.miroir.application.shared.input.SnapshotInputReaders;
import com.miroir.domain.catalog.AdminProductPolicy;

import java.util.*;

public final class AdminWorkbookSupport {
    public static final List<String> COLUMNS =
            List.of(
                    "id",
                    "name",
                    "category",
                    "description",
                    "price",
                    "gender",
                    "availability",
                    "status",
                    "colors",
                    "sizes",
                    "styleTags",
                    "occasionTags",
                    "material",
                    "fitType",
                    "imageUrl",
                    "imagePublicId");
    private final ReadStore store;
    private final WorkbookPort workbook;
    private final AdminSupport admin;

    public AdminWorkbookSupport(ReadStore s, WorkbookPort w, AdminSupport a) {
        store = s;
        workbook = w;
        admin = a;
    }

    public byte[] export(String shopId, String mode) {
        var products =
                admin.products(
                        shopId,
                        SnapshotInputReaders.readAdminFilterQuery(
                                m("missingOnly", "missing".equals(mode) ? "true" : "false")));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (var product : products) {
            var row = m();
            for (String k : COLUMNS) {
                Object value = product.getOrDefault(k, "");
                if (java.util.Arrays.asList("colors", "sizes", "styleTags", "occasionTags")
                        .contains(k))
                    value =
                            arr(value).stream()
                                    .map(v -> str(v))
                                    .collect(java.util.stream.Collectors.joining(", "));
                row.put(k, value);
            }
            rows.add(row);
        }
        if (rows.isEmpty()) {
            var row = m();
            COLUMNS.forEach(k -> row.put(k, ""));
            rows.add(row);
        }
        var notes =
                List.of(
                        m(
                                "Column",
                                "id",
                                "Notes",
                                "Existing id updates product. Empty id creates a new product."),
                        m(
                                "Column",
                                "price",
                                "Notes",
                                "Required for new rows. Use a non-negative number."),
                        m("Column", "gender", "Notes", "Allowed values: female, male, unisex."),
                        m(
                                "Column",
                                "availability",
                                "Notes",
                                "Allowed values: in_stock, out_of_stock."),
                        m(
                                "Column",
                                "status",
                                "Notes",
                                "Allowed values: draft, published, archived, trashed."),
                        m(
                                "Column",
                                "list fields",
                                "Notes",
                                "Use comma-separated values for colors, sizes, styleTags, and occasionTags."));
        return workbook.write(
                List.of(
                        new WorkbookPort.Sheet(
                                "Products", COLUMNS, rows, Collections.nCopies(COLUMNS.size(), 22)),
                        new WorkbookPort.Sheet("Notes", List.of("Column", "Notes"), notes, null)));
    }

    public Map<String, Object> importFile(String shopId, UseCaseRequest.Upload file) {
        require(store.one("shops", m("id", shopId)) != null, 404, "Shop was not found.");
        var data = workbook.read(file.bytes());
        var sheets = data.sheets();
        var rows =
                sheets.getOrDefault(
                        "Products",
                        sheets.isEmpty() ? List.of() : sheets.values().iterator().next());
        List<Map<String, Object>> normalized = new ArrayList<>(), errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            var payload = pick(rows.get(i), COLUMNS.toArray(String[]::new));
            String id = text(payload, "id").trim();
            var previous = id.isEmpty() ? null : store.one("products", m("id", id));
            if (previous != null && !Objects.equals(previous.get("shopId"), shopId)) {
                errors.add(
                        m(
                                "row",
                                i + 2,
                                "field",
                                "id",
                                "message",
                                "Existing product id belongs to another shop."));
                continue;
            }
            if (previous == null && !id.isEmpty() && !seen.add(id))
                errors.add(
                        m(
                                "row",
                                i + 2,
                                "field",
                                "id",
                                "message",
                                "Duplicate new product id in this file."));
            var result = AdminProductPolicy.normalize(payload, previous != null);
            for (String message : result.errors())
                errors.add(m("row", i + 2, "field", "product", "message", message));
            normalized.add(m("id", id, "previous", previous, "payload", payload));
        }
        if (!errors.isEmpty())
            return m(
                    "status",
                    "failed",
                    "totalRows",
                    rows.size(),
                    "successCount",
                    0,
                    "failedCount",
                    rows.size(),
                    "errors",
                    errors);
        List<Map<String, Object>> products = new ArrayList<>();
        for (var row : normalized)
            products.add(
                    admin.saveProduct(
                            shopId,
                            row.get("previous") == null ? null : text(row, "id"),
                            SnapshotInputReaders.readProductEditCommand(obj(row.get("payload")))));
        return m(
                "status",
                "completed",
                "totalRows",
                rows.size(),
                "successCount",
                products.size(),
                "failedCount",
                0,
                "errors",
                List.of(),
                "products",
                products);
    }
}
