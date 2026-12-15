package com.miroir.infrastructure.live;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;
import com.miroir.infrastructure.http.*;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.media.CloudinaryAdapter;
import com.miroir.infrastructure.mongo.MongoStore;
import com.miroir.infrastructure.styling.GenerativeAiAdapter;
import com.mongodb.client.*;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.*;
import java.util.*;

/** Explicitly selected live probe; the filename is excluded from default *Test discovery. */
@EnabledIfEnvironmentVariable(named = "MIROIR_LIVE_PROVIDER_CHECK", matches = "true")
public class LiveProviderProbe {

    private final JsonPort json = new JacksonJsonAdapter();

    private final List<Map<String, Object>> results = new ArrayList<>();

    private final Path root = Path.of(System.getenv("MIROIR_LIVE_ROOT"));

    private final Path report = root.resolve("work/live-provider-report.json"),
            stateFile = root.resolve("work/live-provider-state.json");

    private final Map<String, Object> state = new LinkedHashMap<>();

    private String env(String key) {
        return System.getenv().getOrDefault(key, "");
    }

    private interface Check {

        Map<String, Object> run() throws Exception;
    }

    private String safe(Throwable error) {
        String message =
                error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
        for (var entry : System.getenv().entrySet())
            if (entry.getKey().matches(".*(KEY|SECRET|PASSWORD|TOKEN|MONGODB_URI).*")
                    && !entry.getValue().isBlank())
                message = message.replace(entry.getValue(), "[REDACTED]");
        return message.replaceAll("https?://[^\\s]*[?][^\\s]*", "[URL query redacted]");
    }

    private void check(String name, Check work) throws Exception {
        long start = System.currentTimeMillis();
        var row = m("name", name);
        try {
            row.putAll(work.run());
            row.putIfAbsent("status", "passed");
        } catch (Throwable error) {
            row.putAll(m("status", "failed", "error", safe(error)));
        }
        row.put("durationMs", System.currentTimeMillis() - start);
        results.add(row);
        Files.createDirectories(report.getParent());
        Files.writeString(
                report,
                json.encode(m("stage", env("MIROIR_LIVE_STAGE"), "at", now(), "results", results)));
        Files.writeString(
                root.resolve(
                        "work/live-provider-"
                                + env("MIROIR_LIVE_STAGE").toLowerCase(Locale.ROOT)
                                + ".json"),
                json.encode(m("stage", env("MIROIR_LIVE_STAGE"), "at", now(), "results", results)));
        if (!"Search".equals(env("MIROIR_LIVE_STAGE")))
            Files.writeString(stateFile, json.encode(state));
        System.out.println("LIVE " + name + ": " + row.get("status"));
    }

    private CloudinaryAdapter media() {
        return new CloudinaryAdapter(
                m(
                        "cloud_name",
                        env("CLOUDINARY_CLOUD_NAME"),
                        "api_key",
                        env("CLOUDINARY_API_KEY"),
                        "api_secret",
                        env("CLOUDINARY_API_SECRET")),
                env("CLOUDINARY_FOLDER") + "/migration-check",
                null);
    }

    private GenerativeAiAdapter ai() {
        var config = new HashMap<String, String>();
        for (String key :
                List.of("GEMINI_API_KEY", "GEMINI_EMBEDDING_MODEL", "GEMINI_GENERATION_MODEL"))
            if (!env(key).isBlank()) config.put(key, env(key));
        config.put("GEMINI_EMBEDDING_RETRY_COUNT", "0");
        config.put("GEMINI_RETRY_COUNT", "1");
        return new GenerativeAiAdapter(new JdkHttpAdapter(json), json, config);
    }

    @Test
    void checkConfiguredLiveProviders() throws Exception {
        if (Files.exists(stateFile)) state.putAll(json.decode(Files.readString(stateFile)));
        assertFalse(env("MONGODB_URI").isBlank(), "Old backend Mongo URI is required");
        if ("Gemini".equals(env("MIROIR_LIVE_STAGE"))) {
            assertEquals(
                    "false",
                    env("MIROIR_LIVE_SKIP_GEMINI"),
                    "Use -IncludeGemini to select this live stage");
            check(
                    "gemini-fresh-embedding",
                    () -> {
                        var vector =
                                ai().embed("Casual shirt and pants for office, neutral colors.");
                        assertEquals(3072, vector.size());
                        return m(
                                "model",
                                env("GEMINI_EMBEDDING_MODEL"),
                                "dimensions",
                                vector.size());
                    });
            check(
                    "gemini-real-json-generation",
                    () -> {
                        var response =
                                ai().generate(
                                                "Return only this JSON object:"
                                                        + " {\"ok\":true,\"service\":\"miroir\"}",
                                                true,
                                                90);
                        var data =
                                json.decode(
                                        response.replaceAll("(?s)^```(?:json)?\\s*|\\s*```$", "")
                                                .trim());
                        assertEquals(true, data.get("ok"));
                        return m("model", env("GEMINI_GENERATION_MODEL"), "validJson", true);
                    });
            assertTrue(
                    results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                    "Live Gemini failed; inspect redacted report");
            return;
        }
        if ("Rag".equals(env("MIROIR_LIVE_STAGE"))) {
            rag();
            return;
        }
        if ("Retry".equals(env("MIROIR_LIVE_STAGE"))) {
            assertTrue(
                    Boolean.TRUE.equals(state.get("piapiTerminal")), "Only retry a terminal task");
            assertFalse(
                    Boolean.TRUE.equals(state.get("tryOnRetryUsed")),
                    "The bounded second trial has already been used; resume with Actions");
            state.put("previousPiapiTaskId", state.get("piapiTaskId"));
            var uploaded =
                    media().upload(
                                    new UseCaseRequest.Upload(
                                            "image",
                                            "miroir-migration-front-view.jpg",
                                            "image/jpeg",
                                            Files.readAllBytes(
                                                    root.resolve(
                                                            "../miroir/frontend/public/discover-5.jpg"))));
            state.put("cloudinaryPublicId", uploaded.publicId());
            state.put("modelUrl", uploaded.url());
            state.put("cloudinaryDeleted", false);
            state.remove("piapiTaskId");
            state.put("piapiTerminal", false);
            state.put("tryOnRetryUsed", true);
            Files.writeString(stateFile, json.encode(state));
            actions();
            return;
        }
        if ("Actions".equals(env("MIROIR_LIVE_STAGE"))) {
            actions();
            return;
        }
        if ("Search".equals(env("MIROIR_LIVE_STAGE"))) {
            search();
            return;
        }
        if ("Shipping".equals(env("MIROIR_LIVE_STAGE"))) {
            shipping();
            return;
        }
        check(
                "atlas-native-driver-indexes-and-self-vector-search",
                () -> {
                    try (var store =
                                    com.miroir.infrastructure.mongo.TestTransactions.fixture(
                                            new MongoStore(
                                                    env("MONGODB_URI"), env("MONGODB_DB_NAME")));
                            var client = MongoClients.create(env("MONGODB_URI"))) {
                        store.ping();
                        var db = client.getDatabase(env("MONGODB_DB_NAME"));
                        List<Map<String, Object>> summaries = new ArrayList<>();
                        for (String collection : List.of("products", "outfits", "fashion_rules")) {
                            var c = db.getCollection(collection);
                            var indexes = c.listSearchIndexes().into(new ArrayList<>());
                            var sample =
                                    c.find(
                                                    new Document(
                                                            "embedding.0",
                                                            new Document("$exists", true)))
                                            .projection(new Document("embedding", 1))
                                            .first();
                            List<Map<String, Object>> definitions = new ArrayList<>();
                            for (var index : indexes)
                                definitions.add(
                                        pick(
                                                index,
                                                "name",
                                                "type",
                                                "status",
                                                "queryable",
                                                "latestDefinition"));
                            var summary =
                                    m(
                                            "collection",
                                            collection,
                                            "estimatedCount",
                                            c.estimatedDocumentCount(),
                                            "indexes",
                                            definitions,
                                            "sampleDimension",
                                            sample == null
                                                    ? 0
                                                    : arr(sample.get("embedding")).size());
                            if (sample != null) {
                                String configured =
                                        env(
                                                "MONGODB_"
                                                        + (collection.equals("products")
                                                                ? "PRODUCT"
                                                                : collection.equals("outfits")
                                                                        ? "OUTFIT"
                                                                        : "FASHION_RULE")
                                                        + "_VECTOR_INDEX");
                                var query =
                                        new Document(
                                                "$vectorSearch",
                                                new Document("index", configured)
                                                        .append("path", "embedding")
                                                        .append(
                                                                "queryVector",
                                                                sample.get("embedding"))
                                                        .append("numCandidates", 20)
                                                        .append("limit", 3));
                                var rows =
                                        c.aggregate(
                                                        List.of(
                                                                query,
                                                                new Document(
                                                                        "$project",
                                                                        new Document("_id", 0)
                                                                                .append("id", 1)
                                                                                .append(
                                                                                        "score",
                                                                                        new Document(
                                                                                                "$meta",
                                                                                                "vectorSearchScore")))))
                                                .into(new ArrayList<>());
                                summary.put("selfSearchHits", rows.size());
                                assertFalse(
                                        rows.isEmpty(),
                                        "Vector self-search returned no results for " + collection);
                            }
                            summaries.add(summary);
                        }
                        var garment =
                                db.getCollection("products")
                                        .find(
                                                new Document("status", "published")
                                                        .append(
                                                                "imageUrl",
                                                                new Document(
                                                                        "$regex", "^https://")))
                                        .projection(new Document("imageUrl", 1))
                                        .first();
                        if (garment != null) state.put("garmentUrl", garment.get("imageUrl"));
                        return m("collections", summaries);
                    }
                });
        if ("true".equals(env("MIROIR_LIVE_SKIP_GEMINI")))
            check(
                    "gemini-configured-embedding-and-generation",
                    () ->
                            m(
                                    "status",
                                    "skipped",
                                    "reason",
                                    "Gemini was not explicitly included in this probe; use"
                                            + " -IncludeGemini"));
        else {
            check(
                    "gemini-configured-embedding",
                    () -> {
                        var values =
                                ai().embed("Casual shirt and pants for office, neutral colors.");
                        assertFalse(values.isEmpty());
                        state.put("queryVector", values);
                        return m(
                                "model",
                                env("GEMINI_EMBEDDING_MODEL"),
                                "dimensions",
                                values.size());
                    });
            check(
                    "gemini-configured-generation",
                    () -> {
                        String answer =
                                ai().generate(
                                                "Return only JSON:"
                                                        + " {\"ok\":true,\"service\":\"miroir\"}",
                                                true,
                                                60);
                        assertTrue(answer.contains("miroir"));
                        return m("model", env("GEMINI_GENERATION_MODEL"), "responseReceived", true);
                    });
        }
        check(
                "cloudinary-native-upload-and-download",
                () -> {
                    com.miroir.application.media.UploadedMedia uploaded;
                    if (Boolean.TRUE.equals(state.get("cloudinaryDeleted"))) {
                        state.remove("cloudinaryPublicId");
                        state.remove("modelUrl");
                        state.remove("cloudinaryDeleted");
                    }
                    if (state.containsKey("cloudinaryPublicId"))
                        uploaded =
                                new com.miroir.application.media.UploadedMedia(
                                        text(state, "modelUrl"),
                                        text(state, "cloudinaryPublicId"),
                                        null,
                                        null,
                                        null,
                                        false);
                    else {
                        uploaded =
                                media().upload(
                                                new UseCaseRequest.Upload(
                                                        "image",
                                                        "miroir-migration-check.png",
                                                        "image/png",
                                                        Files.readAllBytes(
                                                                root.resolve(
                                                                        "../miroir/frontend/public/discover-1.png"))));
                        state.put("cloudinaryPublicId", uploaded.publicId());
                        state.put("modelUrl", uploaded.url());
                    }
                    var file =
                            new JdkBinaryHttpAdapter(json)
                                    .download(str(uploaded.url()), "image.png", 30);
                    assertTrue(file.bytes().length > 0);
                    if (Boolean.TRUE.equals(state.get("piapiTerminal"))) {
                        media().delete(text(state, "cloudinaryPublicId"));
                        state.put("cloudinaryDeleted", true);
                    }
                    return m(
                            "uploaded",
                            true,
                            "downloadedBytes",
                            file.bytes().length,
                            "cleanup",
                            Boolean.TRUE.equals(state.get("cloudinaryDeleted"))
                                    ? "deleted"
                                    : "pending-actions");
                });
        assertTrue(
                results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                "Live checks found failures; inspect redacted work/live-provider-report.json");
    }

    private void actions() throws Exception {
        check(
                "piapi-native-create-poll-and-download-one-result",
                () -> {
                    var adapter =
                            new com.miroir.infrastructure.styling.TryOnHttpAdapter(
                                    new JdkHttpAdapter(json),
                                    new JdkBinaryHttpAdapter(json),
                                    "piapi",
                                    env("PIAPI_KEY"),
                                    null,
                                    "https://api.piapi.ai/api/v1",
                                    "https://api.genlook.app/tryon/v1");
                    if (!state.containsKey("piapiTaskId")) {
                        assertTrue(
                                state.containsKey("modelUrl") && state.containsKey("garmentUrl"),
                                "Cloudinary/model and catalog garment are required");
                        var created =
                                adapter.create(
                                        "upper_lower",
                                        1,
                                        m(
                                                "model_input",
                                                state.get("modelUrl"),
                                                "upper_input",
                                                state.get("garmentUrl")));
                        String id = str(at(created, "data.task_id"));
                        assertFalse(id.isBlank(), "PiAPI did not return task ID");
                        state.put("piapiTaskId", id);
                        Files.writeString(stateFile, json.encode(state));
                    }
                    String id = text(state, "piapiTaskId");
                    for (int attempt = 0; attempt < 90; attempt++) {
                        var response = adapter.status(id);
                        String status = str(at(response, "data.status")).toLowerCase(Locale.ROOT);
                        if (attempt % 10 == 0) System.out.println("LIVE PiAPI polling: " + status);
                        if (status.equals("failed") || status.equals("cancelled")) {
                            state.put("piapiTerminal", true);
                            throw new IllegalStateException(
                                    "PiAPI task failed: "
                                            + json.encode(at(response, "data.error")));
                        }
                        if (status.equals("completed")) {
                            state.put("piapiTerminal", true);
                            var urls =
                                    com.miroir.domain.styling.TryOnPolicy.urls(
                                            at(response, "data.output"));
                            assertFalse(
                                    urls.isEmpty(), "Completed PiAPI response has no result URLs");
                            var image =
                                    new JdkBinaryHttpAdapter(json)
                                            .download(urls.getFirst(), "result.jpg", 45);
                            assertTrue(image.bytes().length > 0);
                            return m(
                                    "resultCount",
                                    urls.size(),
                                    "downloadedBytes",
                                    image.bytes().length,
                                    "taskCompleted",
                                    true);
                        }
                        Thread.sleep(3000);
                    }
                    throw new IllegalStateException(
                            "PiAPI remains pending; task ID preserved for resuming without creating"
                                    + " another paid task");
                });
        check(
                "payos-native-create-read-and-cancel-unpaid-link",
                () -> {
                    try (var adapter =
                            new com.miroir.infrastructure.billing.PayOsAdapter(
                                    env("PAYOS_CLIENT_ID"),
                                    env("PAYOS_API_KEY"),
                                    env("PAYOS_CHECKSUM_KEY"))) {
                        if (Boolean.TRUE.equals(state.get("payosCancelled"))) {
                            assertEquals(
                                    "CANCELLED",
                                    adapter.get(number(state.get("payosOrderCode"))).status());
                            return m(
                                    "amount",
                                    2000,
                                    "unpaid",
                                    true,
                                    "cancelled",
                                    true,
                                    "reusedPreviousTestLink",
                                    true);
                        }
                        if (!state.containsKey("payosOrderCode")) {
                            long code = System.currentTimeMillis();
                            state.put("payosOrderCode", code);
                            Files.writeString(stateFile, json.encode(state));
                            adapter.create(
                                    new com.miroir.application.billing.model.PaymentLinkRequest(
                                            code,
                                            2000,
                                            "MIROIR migration test",
                                            env("PAYMENT_RETURN_URL"),
                                            env("PAYMENT_CANCEL_URL"),
                                            List.of(
                                                    new com.miroir.application.billing.model
                                                            .PaymentLinkRequest.Item(
                                                            "Migration integration check",
                                                            1,
                                                            2000)),
                                            "migration-check@example.invalid",
                                            "Migration check"));
                            state.put("payosCreated", true);
                            Files.writeString(stateFile, json.encode(state));
                        }
                        long code = number(state.get("payosOrderCode"));
                        try {
                            var link = adapter.get(code);
                            assertEquals(
                                    2000,
                                    number(link.providerData().get("amount")),
                                    "Unexpected test payment amount");
                            assertFalse("PAID".equals(link.status()), "Test link must stay unpaid");
                        } finally {
                            var sdk =
                                    new vn.payos.PayOS(
                                            env("PAYOS_CLIENT_ID"),
                                            env("PAYOS_API_KEY"),
                                            env("PAYOS_CHECKSUM_KEY"));
                            try {
                                sdk.paymentRequests()
                                        .cancel(
                                                Long.valueOf(code),
                                                "Miroir migration integration check completed");
                                state.put("payosCancelled", true);
                                Files.writeString(stateFile, json.encode(state));
                            } finally {
                                sdk.close();
                            }
                        }
                        assertEquals("CANCELLED", adapter.get(code).status());
                        return m("amount", 2000, "unpaid", true, "cancelled", true);
                    }
                });
        check(
                "cloudinary-cleanup-owned-test-image",
                () -> {
                    if (!state.containsKey("cloudinaryPublicId")) return m("status", "not-needed");
                    if (state.containsKey("piapiTaskId")
                            && !Boolean.TRUE.equals(state.get("piapiTerminal")))
                        return m(
                                "status",
                                "pending",
                                "reason",
                                "Input image retained until the already-created PiAPI task"
                                        + " finishes");
                    media().delete(text(state, "cloudinaryPublicId"));
                    state.put("cloudinaryDeleted", true);
                    return m("deleted", true);
                });
        assertTrue(
                results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                "Live action checks found failures; inspect redacted report");
    }

    private void search() throws Exception {
        check(
                "atlas-native-retrieval-business-filters",
                () -> {
                    try (var client = MongoClients.create(env("MONGODB_URI"));
                            var store =
                                    com.miroir.infrastructure.mongo.TestTransactions.fixture(
                                            new MongoStore(
                                                    env("MONGODB_URI"), env("MONGODB_DB_NAME")))) {
                        var sample =
                                client.getDatabase(env("MONGODB_DB_NAME"))
                                        .getCollection("products")
                                        .find(
                                                new Document(
                                                        "embedding.0",
                                                        new Document("$exists", true)))
                                        .projection(new Document("embedding", 1))
                                        .first();
                        assertNotNull(sample);
                        List<Object> vector = arr(sample.get("embedding"));
                        var gateway =
                                new com.miroir.application.styling.AiGateway() {

                                    public List<Object> embed(String text) {
                                        return vector;
                                    }

                                    public Map<String, Object> recommend(
                                            com.miroir.application.styling.model
                                                            .OutfitGenerationInput
                                                    input) {
                                        return recommend(
                                                com.miroir.infrastructure.styling
                                                        .OutfitPromptEncoder.encode(input));
                                    }

                                    public Map<String, Object> recommend(
                                            Map<String, Object> payload) {
                                        throw new UnsupportedOperationException();
                                    }

                                    public String generate(String text, boolean json, int timeout) {
                                        throw new UnsupportedOperationException();
                                    }
                                };
                        var retrieval =
                                new com.miroir.application.styling.RetrievalSupport(
                                        store,
                                        gateway,
                                        false,
                                        Map.of(
                                                "products",
                                                env("MONGODB_PRODUCT_VECTOR_INDEX"),
                                                "outfits",
                                                env("MONGODB_OUTFIT_VECTOR_INDEX"),
                                                "fashion_rules",
                                                env("MONGODB_FASHION_RULE_VECTOR_INDEX")));
                        List<Map<String, Object>> cases = new ArrayList<>();
                        for (String gender : List.of("", "female", "male")) {
                            var result =
                                    retrieval.retrieve(
                                            com.miroir.application.styling.model.OutfitRequest
                                                    .normalize(
                                                            com.miroir.application.shared.input
                                                                    .SnapshotInputReaders
                                                                    .readOutfitRecommendationCommand(
                                                                            m(
                                                                                    "prompt",
                                                                                    "Casual shirt"
                                                                                        + " and pants"
                                                                                        + " for office",
                                                                                    "gender",
                                                                                    gender,
                                                                                    "budget",
                                                                                    m(
                                                                                            "max",
                                                                                            1000000),
                                                                                    "desiredOutfitCount",
                                                                                    5))),
                                            m());
                            var products = docs(result.get("products"));
                            for (var product : products) {
                                assertEquals("published", product.get("status"));
                                assertTrue(number(product.get("price")) <= 1000000);
                                assertTrue(
                                        docs(product.get("variants")).stream()
                                                .anyMatch(
                                                        v ->
                                                                yes(v.get("active"))
                                                                        && number(
                                                                                        v.get(
                                                                                                "stockQuantity"))
                                                                                > 0));
                                assertTrue(
                                        docs(product.get("variants")).stream()
                                                .noneMatch(v -> v.containsKey("costPrice")));
                            }
                            cases.add(
                                    m(
                                            "gender",
                                            gender,
                                            "productCount",
                                            products.size(),
                                            "retrievalMode",
                                            result.get("retrievalMode"),
                                            "reviewCount",
                                            arr(result.get("reviewSummaries")).size()));
                        }
                        return m(
                                "embeddingSource",
                                "Existing Atlas document vector, not a fresh Gemini embedding",
                                "dimension",
                                vector.size(),
                                "cases",
                                cases);
                    }
                });
        assertTrue(
                results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                "Native Atlas retrieval failed; inspect redacted report");
    }

    private void shipping() throws Exception {
        check(
                "ghn-native-geography-and-quote-with-test-locality",
                () -> {
                    try (var store =
                            com.miroir.infrastructure.mongo.TestTransactions.fixture(
                                    new MongoStore(env("MONGODB_URI"), env("MONGODB_DB_NAME")))) {
                        var config =
                                store.one(
                                        "shop_shipping_configs",
                                        m("provider", "GHN", "is_active", true));
                        if (config == null) return m("status", "not-configured");
                        String token = str(at(config, "credentials.api_token"));
                        assertFalse(token.isBlank(), "Stored carrier token is missing");
                        String base =
                                "PRODUCTION".equals(config.get("environment"))
                                        ? "https://online-gateway.ghn.vn"
                                        : "https://dev-online-gateway.ghn.vn";
                        var http = new JdkHttpAdapter(json);
                        var headers = Map.of("Token", token);
                        try {
                            var provinces =
                                    docs(
                                            http.request(
                                                            "GET",
                                                            base
                                                                    + "/shiip/public-api/master-data/province",
                                                            headers,
                                                            null,
                                                            15)
                                                    .get("data"));
                            assertFalse(provinces.isEmpty());
                            var province =
                                    provinces.stream()
                                            .filter(p -> "Hà Nội".equals(p.get("ProvinceName")))
                                            .findFirst()
                                            .orElseThrow();
                            var districts =
                                    docs(
                                            http.request(
                                                            "GET",
                                                            base
                                                                    + "/shiip/public-api/master-data/district?province_id="
                                                                    + province.get("ProvinceID"),
                                                            headers,
                                                            null,
                                                            15)
                                                    .get("data"));
                            assertFalse(districts.isEmpty());
                            var district = districts.getFirst();
                            var wards =
                                    docs(
                                            http.request(
                                                            "GET",
                                                            base
                                                                    + "/shiip/public-api/master-data/ward?district_id="
                                                                    + district.get("DistrictID"),
                                                            headers,
                                                            null,
                                                            15)
                                                    .get("data"));
                            assertFalse(wards.isEmpty());
                            var ward = wards.getFirst();
                            var fixture = copy(config);
                            fixture.put(
                                    "pickup_address",
                                    m(
                                            "province_name",
                                            province.get("ProvinceName"),
                                            "district_name",
                                            district.get("DistrictName"),
                                            "ward_name",
                                            ward.get("WardName"),
                                            "address_detail",
                                            "Integration quote only"));
                            var fee =
                                    new com.miroir.infrastructure.shipping.CarrierHttpAdapter(
                                                    http, "SANDBOX")
                                            .fee(
                                                    new com.miroir.application.shipping.model
                                                            .CarrierRateQuery(
                                                            text(province, "ProvinceName"),
                                                            text(district, "DistrictName"),
                                                            text(ward, "WardName"),
                                                            "Integration quote only",
                                                            1000,
                                                            100000),
                                                    fixture);
                            assertNotNull(fee.fee());
                            return m(
                                    "environment",
                                    config.get("environment"),
                                    "geographyRead",
                                    true,
                                    "fee",
                                    fee.fee(),
                                    "testLocalityOnly",
                                    true,
                                    "shipmentCreated",
                                    false);
                        } catch (Throwable e) {
                            throw new IllegalStateException(safe(e).replace(token, "[REDACTED]"));
                        }
                    }
                });
        assertTrue(
                results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                "Carrier check failed; inspect redacted report");
    }

    private void rag() throws Exception {
        assertEquals(
                "false",
                env("MIROIR_LIVE_SKIP_GEMINI"),
                "Use -IncludeGemini for fresh embedding and real generation");
        check(
                "atlas-rag-fresh-embedding-to-grounded-real-generation",
                () -> {
                    try (var store =
                            com.miroir.infrastructure.mongo.TestTransactions.fixture(
                                    new MongoStore(env("MONGODB_URI"), env("MONGODB_DB_NAME")))) {
                        var delegate = ai();
                        var counters = new java.util.concurrent.atomic.AtomicInteger[2];
                        counters[0] = new java.util.concurrent.atomic.AtomicInteger();
                        counters[1] = new java.util.concurrent.atomic.AtomicInteger();
                        final String[] generationError = {null};
                        var observed =
                                new com.miroir.application.styling.AiGateway() {

                                    public List<Object> embed(String text) {
                                        var result = delegate.embed(text);
                                        counters[0].incrementAndGet();
                                        return result;
                                    }

                                    public Map<String, Object> recommend(
                                            com.miroir.application.styling.model
                                                            .OutfitGenerationInput
                                                    input) {
                                        return recommend(
                                                com.miroir.infrastructure.styling
                                                        .OutfitPromptEncoder.encode(input));
                                    }

                                    public Map<String, Object> recommend(
                                            Map<String, Object> payload) {
                                        try {
                                            var result = delegate.recommend(payload);
                                            counters[1].incrementAndGet();
                                            return result;
                                        } catch (RuntimeException e) {
                                            generationError[0] = safe(e);
                                            throw e;
                                        }
                                    }

                                    public String generate(
                                            String text, boolean asJson, int timeout) {
                                        return delegate.generate(text, asJson, timeout);
                                    }
                                };
                        var retrieval =
                                new com.miroir.application.styling.RetrievalSupport(
                                        store,
                                        observed,
                                        false,
                                        Map.of(
                                                "products",
                                                env("MONGODB_PRODUCT_VECTOR_INDEX"),
                                                "outfits",
                                                env("MONGODB_OUTFIT_VECTOR_INDEX"),
                                                "fashion_rules",
                                                env("MONGODB_FASHION_RULE_VECTOR_INDEX")));
                        String marker = "migration-rag-test-" + UUID.randomUUID();
                        var request =
                                m(
                                        "prompt",
                                        "Phối áo và quần đi làm phong cách thanh lịch, ngân sách"
                                                + " dưới 2000000 VND",
                                        "desiredOutfitCount",
                                        1,
                                        "budget",
                                        m("max", 2000000));
                        try {
                            var context =
                                    retrieval.retrieve(
                                            com.miroir.application.styling.model.OutfitRequest
                                                    .normalize(
                                                            com.miroir.application.shared.input
                                                                    .SnapshotInputReaders
                                                                    .readOutfitRecommendationCommand(
                                                                            request)),
                                            m());
                            assertFalse(
                                    docs(context.get("products")).isEmpty(),
                                    "No eligible products after subscription/stock filters");
                            assertTrue(
                                    text(context, "retrievalMode").startsWith("vector"),
                                    "Expected actual vector retrieval rather than quota fallback");
                            var usecase =
                                    new com.miroir.application.styling.usecase
                                            .RecommendOutfitUseCase(
                                            retrieval,
                                            new com.miroir.application.styling.FashionMemorySupport(
                                                    store,
                                                    com.miroir.infrastructure.mongo
                                                            .ExtendedDomainServices.fashionFeedback(
                                                            store)),
                                            observed,
                                            new com.miroir.application.reporting
                                                    .ShopAnalyticsSupport(
                                                    store,
                                                    new com.miroir.infrastructure.mongo.reporting
                                                            .MongoAnalyticsProjectionAdapter(
                                                            store)));
                            var result =
                                    usecase.execute(
                                            marker,
                                            com.miroir.application.shared.input.SnapshotInputReaders
                                                    .readOutfitRecommendationCommand(request));
                            assertTrue(
                                    counters[1].get() > 0,
                                    "No successful real generation: " + generationError[0]);
                            assertFalse(
                                    docs(result.get("outfits")).isEmpty(),
                                    "Generation produced no complete grounded outfit");
                            assertFalse(
                                    json.encode(result).contains("costPrice"),
                                    "Private cost data must not enter public recommendation");
                            for (var outfit : docs(result.get("outfits")))
                                for (var item : docs(outfit.get("items")))
                                    assertNotNull(
                                            store.one("products", m("id", at(item, "product.id"))));
                            return m(
                                    "mode",
                                    at(result, "retrieval.mode"),
                                    "retrievedProducts",
                                    at(result, "retrieval.productCount"),
                                    "outfits",
                                    arr(result.get("outfits")).size(),
                                    "successfulEmbeddings",
                                    counters[0].get(),
                                    "successfulGenerations",
                                    counters[1].get(),
                                    "testEventsRemoved",
                                    true);
                        } finally {
                            store.delete("shop_events", m("userId", marker), true);
                        }
                    }
                });
        assertTrue(
                results.stream().noneMatch(r -> "failed".equals(r.get("status"))),
                "Live RAG failed; inspect redacted report");
    }
}
