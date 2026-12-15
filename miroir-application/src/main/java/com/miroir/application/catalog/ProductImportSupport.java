package com.miroir.application.catalog;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.MediaPort;
import com.miroir.application.shared.*;
import com.miroir.domain.catalog.*;

import java.util.*;

public final class ProductImportSupport {

    public static final List<String> COLUMNS =
            List.of(
                    "id",
                    "name",
                    "category",
                    "description",
                    "price",
                    "availability",
                    "colors",
                    "sizes",
                    "imageUrl");

    public static final List<String> FIT =
            List.of(
                    "productId",
                    "sku",
                    "fitCategory",
                    "fitIntent",
                    "chest",
                    "waist",
                    "hips",
                    "shoulder",
                    "length",
                    "sleeveLength",
                    "inseam",
                    "outseam");

    public static final List<String> COST = List.of("productId", "sku", "costPrice");

    private final ReadStore store;

    private final CatalogJobCommands jobs;

    private final com.miroir.application.catalog.usecase.SaveProductUseCase productCommands;

    private final ProductEmbeddingPort embeddings;

    private final WorkbookPort workbook;

    private final MediaPort media;

    private final CatalogSupport catalog;

    public ProductImportSupport(
            ReadStore s,
            WorkbookPort w,
            MediaPort m,
            CatalogSupport c,
            ProductEmbeddingPort embeddings,
            CatalogJobCommands jobs,
            com.miroir.application.catalog.usecase.SaveProductUseCase
                    transactionalSaveProductUseCase,
            ImportProductRowUseCase importProductRowUseCase) {
        this.jobs = jobs;
        this.productCommands = transactionalSaveProductUseCase;
        this.embeddings = embeddings;
        store = s;
        workbook = w;
        media = m;
        catalog = c;
        this.importProductRowUseCase = importProductRowUseCase;
    }

    public byte[] template() {
        var products =
                m(
                        "id",
                        "",
                        "name",
                        "Linen Shirt",
                        "category",
                        "Shirts",
                        "description",
                        "Breathable everyday linen shirt.",
                        "price",
                        590000,
                        "availability",
                        "in_stock",
                        "colors",
                        "white, beige",
                        "sizes",
                        "S, M, L",
                        "imageUrl",
                        "https://example.com/product.jpg");
        var fit =
                m(
                        "productId",
                        "Paste an existing product ID",
                        "sku",
                        "LINEN-S-WHITE",
                        "fitCategory",
                        "top",
                        "fitIntent",
                        "regular",
                        "chest",
                        104,
                        "waist",
                        98,
                        "hips",
                        "",
                        "shoulder",
                        44,
                        "length",
                        70,
                        "sleeveLength",
                        62,
                        "inseam",
                        "",
                        "outseam",
                        "");
        var cost =
                m(
                        "productId",
                        "Paste an existing product ID",
                        "sku",
                        "LINEN-S-WHITE",
                        "costPrice",
                        250000);
        List<Map<String, Object>> notes =
                List.of(
                        m(
                                "Column",
                                "category",
                                "Notes",
                                "The category of the product (e.g., T-shirt, Jeans, Dress,"
                                    + " Accessories)."),
                        m(
                                "Column",
                                "availability",
                                "Notes",
                                "Allowed values: in_stock, out_of_stock."),
                        m(
                                "Column",
                                "description",
                                "Notes",
                                "Optional product description (including fabric material, length,"
                                    + " width, waist, etc.) shown to customers and used by AI"
                                    + " Stylist."),
                        m(
                                "Column",
                                "colors",
                                "Notes",
                                "Use comma-separated values, for example: white, beige."),
                        m(
                                "Column",
                                "sizes",
                                "Notes",
                                "Use comma-separated values, for example: S, M, L."),
                        m(
                                "Column",
                                "imageUrl",
                                "Notes",
                                "Use a public http(s) URL, or place an image in this row and it"
                                    + " will be uploaded."),
                        m(
                                "Column",
                                "manager fields",
                                "Notes",
                                "Gender, status, style tags, occasion tags, and fit type are"
                                    + " managed by the system team."));
        return workbook.write(
                List.of(
                        new WorkbookPort.Sheet(
                                "Products",
                                COLUMNS,
                                List.of(products),
                                COLUMNS.stream()
                                        .map(
                                                k ->
                                                        "description".equals(k)
                                                                ? 48
                                                                : "imageUrl".equals(k) ? 42 : 22)
                                        .toList()),
                        new WorkbookPort.Sheet(
                                "FitMeasurements",
                                FIT,
                                List.of(fit),
                                FIT.stream()
                                        .map(
                                                k ->
                                                        java.util.Arrays.asList("productId", "sku")
                                                                        .contains(k)
                                                                ? 30
                                                                : 18)
                                        .toList()),
                        new WorkbookPort.Sheet("VariantCosts", COST, List.of(cost), null),
                        new WorkbookPort.Sheet(
                                "Notes", List.of("Column", "Notes"), notes, List.of(28, 90))));
    }

    public Map<String, Object> get(String owner, String id) {
        var job = store.one("product_import_jobs", m("id", id, "ownerId", owner));
        require(job != null, 404, "Import job was not found.");
        return job;
    }

    private List<Map<String, Object>> productsSheet(WorkbookPort.Data data) {
        var sheets = data.sheets();
        return sheets.getOrDefault(
                "Products", sheets.isEmpty() ? List.of() : sheets.values().iterator().next());
    }

    private ProductPolicy.Normalized normalize(Map<String, Object> row) {
        var out = m();
        List<String> errors = new ArrayList<>();
        String name = text(row, "name").trim();
        if (name.isEmpty()) errors.add("name is required.");
        else out.put("name", name);
        double price = ProductPolicy.numberValue(row.get("price"));
        if (!Double.isFinite(price) || price < 0)
            errors.add("price must be a non-negative number.");
        else out.put("price", price);
        if (!java.util.Arrays.asList("in_stock", "out_of_stock").contains(row.get("availability")))
            errors.add("availability must be one of: in_stock, out_of_stock.");
        else out.put("availability", row.get("availability"));
        for (String key : List.of("sizes", "colors"))
            if (row.containsKey(key)) out.put(key, ProductPolicy.strings(row.get(key)));
        for (String key : List.of("category", "description"))
            if (row.containsKey(key)) out.put(key, text(row, key).trim());
        String image = text(row, "imageUrl").trim();
        if (!image.isEmpty()) {
            out.put("imageUrl", image);
            if (!image.matches("(?i)^https?://\\S+$"))
                errors.add("imageUrl must be a valid http(s) URL.");
        }
        return new ProductPolicy.Normalized(out, errors);
    }

    private void persist(Map<String, Object> job) {
        var patch = copy(job);
        patch.remove("_id");
        jobs.update(
                com.miroir.domain.catalog.model.CatalogJob.Kind.PRODUCT_IMPORT,
                text(job, "id"),
                patch);
    }

    private Map<String, Object> error(int row, String field, String message) {
        return m("row", row, "field", field, "message", message);
    }

    public Map<String, Object> importFile(String owner, UseCaseRequest.Upload file) {
        Date now = now();
        var job =
                m(
                        "id",
                        id(),
                        "ownerId",
                        owner,
                        "shopId",
                        null,
                        "fileName",
                        file.filename(),
                        "status",
                        "processing",
                        "totalRows",
                        0,
                        "successCount",
                        0,
                        "failedCount",
                        0,
                        "errors",
                        List.of(),
                        "createdAt",
                        now,
                        "completedAt",
                        null);
        jobs.create(com.miroir.domain.catalog.model.CatalogJob.Kind.PRODUCT_IMPORT, job);
        try {
            var data = workbook.read(file.bytes());
            var rows = productsSheet(data);
            var fit = data.sheets().getOrDefault("FitMeasurements", List.of());
            var costs = data.sheets().getOrDefault("VariantCosts", List.of());
            job.put("totalRows", rows.size() + fit.size() + costs.size());
            var shops = store.find("shops", m("ownerId", owner), m(), 0, 0);
            List<Map<String, Object>> errors = new ArrayList<>(), normalized = new ArrayList<>();
            if (shops.isEmpty())
                errors.add(error(0, "shopSlug", "Create a shop before importing products."));
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (shops.isEmpty()) {
                    errors.add(error(i + 2, "shop", "Create one shop before importing products."));
                    continue;
                }
                var result = normalize(pick(row, COLUMNS.toArray(String[]::new)));
                for (String message : result.errors()) errors.add(error(i + 2, "product", message));
                String productId = text(row, "id").trim();
                if (!productId.isEmpty()) {
                    var existing = store.one("products", m("id", productId));
                    if (existing != null
                            && shops.stream()
                                    .noneMatch(
                                            s ->
                                                    Objects.equals(
                                                            s.get("id"), existing.get("shopId"))))
                        errors.add(
                                error(
                                        i + 2,
                                        "id",
                                        "Existing product id belongs to another owner."));
                }
                normalized.add(
                        m(
                                "rowNumber",
                                i + 2,
                                "productId",
                                productId,
                                "shopId",
                                shops.getFirst().get("id"),
                                "payload",
                                result.value()));
            }
            if (!errors.isEmpty()) {
                job.putAll(
                        m(
                                "status",
                                "failed",
                                "failedCount",
                                rows.size(),
                                "errors",
                                errors,
                                "completedAt",
                                now()));
                persist(job);
                return job;
            }
            for (var row : normalized) {
                var image = data.images().get((int) number(row.get("rowNumber")));
                if (image != null) {
                    var uploaded = media.upload(image);
                    obj(row.get("payload"))
                            .putAll(
                                    m(
                                            "imageUrl",
                                            uploaded.url(),
                                            "imagePublicId",
                                            uploaded.publicId()));
                }
            }
            List<Map<String, Object>> products = new ArrayList<>();
            for (var row : normalized) {
                String productId = text(row, "productId").isBlank() ? id() : text(row, "productId");
                var existing = store.one("products", m("id", productId));
                var patch = copy(obj(row.get("payload")));
                patch.putAll(m("shopId", row.get("shopId"), "updatedAt", now()));
                Map<String, Object> product;
                if (existing != null) {
                    product = copy(existing);
                    product.putAll(patch);
                    String hash = EmbeddingText.hash(EmbeddingText.product(product));
                    boolean ready =
                            hash.equals(existing.get("embeddingTextHash"))
                                    && !yes(existing.get("embeddingStale"))
                                    && !arr(existing.get("embedding")).isEmpty();
                    if (ready) patch.putAll(m("embeddingStale", false, "embeddingTextHash", hash));
                    else
                        patch.putAll(
                                m(
                                        "embeddingStale",
                                        true,
                                        "embeddingTextHash",
                                        null,
                                        "embeddingUpdatedAt",
                                        null));
                    product = persistProduct(productId, text(row, "shopId"), patch, false);
                } else {
                    product =
                            m(
                                    "id",
                                    productId,
                                    "status",
                                    "draft",
                                    "category",
                                    "",
                                    "description",
                                    "",
                                    "gender",
                                    "unisex",
                                    "colors",
                                    List.of(),
                                    "styleTags",
                                    List.of(),
                                    "occasionTags",
                                    List.of(),
                                    "fitType",
                                    "",
                                    "embeddingStale",
                                    true,
                                    "embeddingTextHash",
                                    null,
                                    "embeddingUpdatedAt",
                                    null);
                    product.putAll(patch);
                    product.put("createdAt", now());
                    product = persistProduct(productId, text(row, "shopId"), product, true);
                }
                products.add(catalog.publicProduct(product, true));
            }
            var shopIds = normalized.stream().map(r -> r.get("shopId")).distinct().toList();
            long ready = products.stream().filter(p -> !yes(p.get("embeddingStale"))).count();
            job.putAll(
                    m(
                            "shopId",
                            shopIds.size() == 1 ? shopIds.getFirst() : null,
                            "status",
                            "completed"));
            var fitResult = apply(owner, fit, false);
            var costResult = apply(owner, costs, true);
            var allErrors = new ArrayList<>(docs(fitResult.get("errors")));
            allErrors.addAll(docs(costResult.get("errors")));
            job.putAll(
                    m(
                            "successCount",
                            products.size()
                                    + number(fitResult.get("successCount"))
                                    + number(costResult.get("successCount")),
                            "failedCount",
                            allErrors.size(),
                            "errors",
                            allErrors,
                            "completedAt",
                            now(),
                            "products",
                            products,
                            "aiReadyCount",
                            ready,
                            "aiUpdateRequiredCount",
                            products.size() - ready));
            var stored = copy(job);
            stored.put("products", products.stream().map(p -> p.get("id")).toList());
            persist(stored);
            return job;
        } catch (RuntimeException e) {
            job.putAll(
                    m(
                            "status",
                            "failed",
                            "failedCount",
                            job.get("totalRows"),
                            "errors",
                            List.of(
                                    error(
                                            0,
                                            "file",
                                            e.getMessage() == null
                                                    ? "Could not parse Excel file."
                                                    : e.getMessage())),
                            "completedAt",
                            now()));
            persist(job);
            return job;
        }
    }

    private Map<String, Object> apply(String owner, List<Map<String, Object>> rows, boolean cost) {
        List<Map<String, Object>> errors = new ArrayList<>();
        long success = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            int r = i + 2;
            String productId = text(row, "productId").trim();
            if ("paste an existing product id".equalsIgnoreCase(productId)) continue;
            String sku = text(row, "sku").trim();
            if (cost) sku = sku.toUpperCase(Locale.ROOT);
            double price = ProductPolicy.numberValue(row.get("costPrice"));
            if (cost
                    && (productId.isEmpty()
                            || sku.isEmpty()
                            || !Double.isFinite(price)
                            || price < 0
                            || price != Math.floor(price)
                            || price > 9007199254740991d)) {
                errors.add(
                        error(
                                r,
                                "VariantCosts",
                                "Valid productId, sku and non-negative integer costPrice are"
                                    + " required."));
                continue;
            }
            if (!cost && (productId.isEmpty() || sku.isEmpty())) {
                errors.add(error(r, "productId/sku", "productId and sku are required."));
                continue;
            }
            String category = text(row, "fitCategory").trim(),
                    intent =
                            text(row, "fitIntent").isBlank()
                                    ? "regular"
                                    : text(row, "fitIntent").trim();
            var measurements = m();
            if (!cost) {
                if (!java.util.Arrays.asList("top", "bottom", "dress", "outerwear")
                        .contains(category)) {
                    errors.add(
                            error(
                                    r,
                                    "fitCategory",
                                    "fitCategory must be top, bottom, dress, or outerwear."));
                    continue;
                }
                if (!java.util.Arrays.asList("slim", "regular", "relaxed").contains(intent)) {
                    errors.add(
                            error(r, "fitIntent", "fitIntent must be slim, regular, or relaxed."));
                    continue;
                }
                boolean invalid = false;
                for (String k : FIT.subList(4, FIT.size())) {
                    if (row.get(k) == null || "".equals(row.get(k))) continue;
                    double value = ProductPolicy.numberValue(row.get(k));
                    if (!Double.isFinite(value) || value <= 0) {
                        errors.add(error(r, k, "Measurement must be a positive number in cm."));
                        invalid = true;
                    } else measurements.put(k, value);
                }
                if (invalid || measurements.isEmpty()) {
                    if (!invalid)
                        errors.add(
                                error(
                                        r,
                                        "measurements",
                                        "Provide at least one garment measurement."));
                    continue;
                }
            }
            var product = store.one("products", m("id", productId));
            if (product == null && !cost) {
                errors.add(error(r, "productId", "Product was not found."));
                continue;
            }
            var shop =
                    product == null
                            ? null
                            : store.one("shops", m("id", product.get("shopId"), "ownerId", owner));
            if (shop == null && !cost) {
                errors.add(error(r, "productId", "Product does not belong to your shop."));
                continue;
            }
            var variants =
                    product == null
                            ? new ArrayList<Map<String, Object>>()
                            : new ArrayList<>(docs(product.get("variants")));
            int index = -1;
            for (int v = 0; v < variants.size(); v++)
                if (sku.equals(
                        cost
                                ? text(variants.get(v), "sku")
                                : text(variants.get(v), "sku").trim())) {
                    index = v;
                    break;
                }
            if (shop == null || index < 0) {
                errors.add(
                        error(
                                r,
                                cost ? "VariantCosts" : "sku",
                                cost
                                        ? "Product/SKU not found in your shop."
                                        : "Variant SKU was not found on this product."));
                continue;
            }
            var variant = copy(variants.get(index));
            variant.put(cost ? "costPrice" : "fitMeasurements", cost ? (long) price : measurements);
            variants.set(index, variant);
            var patch = m("variants", variants, "updatedAt", now());
            if (!cost) patch.putAll(m("fitCategory", category, "fitIntent", intent));
            persistProduct(productId, text(product, "shopId"), patch, false);
            success++;
        }
        return m("successCount", success, "errors", errors);
    }

    private Map<String, Object> persistProduct(
            String id, String shop, Map<String, Object> fields, boolean create) {
        return importProductRowUseCase.execute(id, shop, fields, create);
    }

    private final ImportProductRowUseCase importProductRowUseCase;
}
