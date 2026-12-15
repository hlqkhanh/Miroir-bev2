import com.miroir.infrastructure.catalog.GeminiProductImageGateway;
import com.miroir.infrastructure.http.JdkHttpAdapter;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import com.miroir.application.shared.ProviderException;
import com.mongodb.client.MongoClients;
import org.bson.Document;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Opt-in smoke: three paid Gemini calls and one temporary Atlas product, always removed. */
class ProductImageLiveProbe {
    public static void main(String[] args) throws Exception {
        var json = new JacksonJsonAdapter();
        var report = new LinkedHashMap<String, Object>();
        report.put("at", java.time.Instant.now().toString());
        String uri = System.getenv("MONGODB_URI");
        if (uri == null) uri = System.getenv("MONGO_URI");
        String id = "image-smoke-" + UUID.randomUUID();
        int exit = 0;
        try (var client = MongoClients.create(uri)) {
            var products = client.getDatabase(System.getenv("MONGODB_DB_NAME")).getCollection("products");
            try {
                var sample = products.find(new Document("imageUrl", new Document("$regex", "^https://res\\.cloudinary\\.com/")))
                        .projection(new Document("imageUrl", 1)).first();
                if (sample == null) throw new IllegalStateException("No approved pilot photo");
                var gateway = new GeminiProductImageGateway(new JdkHttpAdapter(json), json, AiCircuitBreakers.defaults(),
                        System.getenv("GEMINI_API_KEY"), "https://generativelanguage.googleapis.com/v1beta",
                        "gemini-3.5-flash-lite", "gemini-embedding-2", 768, Set.of("res.cloudinary.com"), false);
                var image = gateway.load(sample.getString("imageUrl"));
                report.put("imageDownloaded", true);
                var attributes = gateway.analyze(image);
                report.put("structuredAnalysis", true);
                var vector = gateway.embed(image);
                report.put("imageVectorDimensions", vector.values().size());
                var query = gateway.query(attributes.visualDescription().isBlank() ? "clothing product" : attributes.visualDescription());
                report.put("queryVectorDimensions", query.values().size());
                products.insertOne(new Document("id", id).append("shopId", id).append("status", "published")
                        .append("price", 1).append("gender", "unisex").append("imageEmbeddingUsable", true)
                        .append("imageEmbeddingModel", vector.model()).append("imageEmbeddingDimensions", vector.dimensions())
                        .append("imageEmbedding", vector.values()));
                String index = "products_embedding_index";
                boolean found = false;
                for (int attempt = 0; attempt < 30 && !found; attempt++) {
                    var search = new Document("index", index).append("path", "imageEmbedding")
                            .append("queryVector", query.values()).append("numCandidates", 20).append("limit", 1)
                            .append("filter", new Document("shopId", id).append("status", "published")
                                    .append("imageEmbeddingUsable", true).append("imageEmbeddingModel", vector.model())
                                    .append("imageEmbeddingDimensions", 768).append("price", new Document("$gte", 1)));
                    var result = products.aggregate(List.of(new Document("$vectorSearch", search),
                            new Document("$project", new Document("id", 1)))).first();
                    found = result != null && id.equals(result.getString("id"));
                    if (!found) Thread.sleep(2000);
                }
                if (!found) throw new IllegalStateException("Atlas did not return the isolated image vector");
                report.put("atlasImageVectorSearch", true);
                report.put("status", "passed");
            } catch (Exception error) {
                report.put("status", "failed");
                report.put("errorType", error.getClass().getSimpleName());
                if (error instanceof ProviderException provider) {
                    report.put("providerStatus", provider.status());
                    Object detail = provider.data().get("error");
                    if (detail instanceof Map<?, ?> message) {
                        String reason = String.valueOf(message.get("message"));
                        reason = reason.replace(System.getenv("GEMINI_API_KEY"), "[redacted]");
                        report.put("providerReason", reason.substring(0, Math.min(400, reason.length())));
                    }
                }
                exit = 1;
            } finally {
                products.deleteOne(new Document("id", id).append("shopId", id));
                report.put("fixtureRemoved", products.countDocuments(new Document("id", id)) == 0);
            }
        }
        Files.writeString(Path.of("work/product-image-validation/live-provider.json"), json.encode(report));
        System.out.println(json.encode(report));
        System.exit(exit);
    }
}
