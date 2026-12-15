package com.miroir.infrastructure.mongo;

import com.miroir.application.shared.*;
import com.mongodb.client.*;
import com.mongodb.client.model.*;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;

import org.bson.Document;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;

import java.util.*;
import java.util.function.Consumer;

public final class MongoStore implements Store, AutoCloseable {
    private final MongoClient client;
    private final MongoTemplate template;
    private final MongoTransactionManager transactionManager;

    public MongoStore(String uri, String name) {
        this(uri, name, settings -> {});
    }

    public MongoStore(
        String uri,
        String name,
        Consumer<MongoClientSettings.Builder> customizeClient
    ) {
        if (uri == null || name == null)
            throw new IllegalArgumentException("Set MONGODB_URI and MONGODB_DB_NAME explicitly.");
        var settings = MongoClientSettings.builder().applyConnectionString(new ConnectionString(uri));
        customizeClient.accept(settings);
        client = MongoClients.create(settings.build());
        var factory = new SimpleMongoClientDatabaseFactory(client, name);
        template = new MongoTemplate(factory);
        ((MappingMongoConverter) template.getConverter())
                .setTypeMapper(new DefaultMongoTypeMapper(null));
        transactionManager = new RetryingMongoTransactionManager(factory);
    }

    private Document d(Map<String, Object> x) {
        return new Document(x);
    }

    private MongoCollection<Document> c(String n) {
        return template.getCollection(n);
    }

    public MongoTemplate template() {
        return template;
    }

    public MongoClient client() {
        return client;
    }

    public MongoTransactionManager transactionManager() {
        return transactionManager;
    }

    public void ensureIndexes(JsonPort json) {
        try (var input = getClass().getClassLoader().getResourceAsStream("mongo-indexes.json")) {
            if (input == null) throw new IllegalStateException("Missing index definitions");
            var spec =
                    json.decode(
                            new String(
                                    input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            var legacy = com.miroir.domain.shared.Values.obj(spec.get("legacyIndexToRemove"));
            try {
                c(String.valueOf(legacy.get("collection")))
                        .dropIndex(String.valueOf(legacy.get("name")));
            } catch (com.mongodb.MongoCommandException e) {
                if (e.getErrorCode() != 27 && e.getErrorCode() != 26) throw e;
            }
            for (var entry : com.miroir.domain.shared.Values.docs(spec.get("indexes"))) {
                var options = com.miroir.domain.shared.Values.obj(entry.get("options"));
                var index = new IndexOptions().unique(Boolean.TRUE.equals(options.get("unique")));
                if (options.containsKey("partialFilterExpression"))
                    index.partialFilterExpression(
                            d(
                                    com.miroir.domain.shared.Values.obj(
                                            options.get("partialFilterExpression"))));
                if (options.containsKey("expireAfterSeconds"))
                    index.expireAfter(
                            com.miroir.domain.shared.Values.number(
                                    options.get("expireAfterSeconds")),
                            java.util.concurrent.TimeUnit.SECONDS);
                c(String.valueOf(entry.get("collection")))
                        .createIndex(
                                d(com.miroir.domain.shared.Values.obj(entry.get("keys"))), index);
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not load index definitions", e);
        }
    }

    public void ping() {
        template.executeCommand(new Document("ping", 1));
    }

    public void ensureAdminIndex() {
        c("admin_users").createIndex(new Document("email", 1), new IndexOptions().unique(true));
    }

    public Map<String, Object> one(String n, Map<String, Object> f) {
        Document x = template.execute(n, collection -> collection.find(d(f)).first());
        return x == null ? null : new LinkedHashMap<>(x);
    }

    public List<Map<String, Object>> find(
            String n, Map<String, Object> f, Map<String, Object> sort, int skip, int limit) {
        return template.execute(
                n,
                collection -> {
                    var q = collection.find(d(f));
                    if (!sort.isEmpty()) q = q.sort(d(sort));
                    if (skip > 0) q = q.skip(skip);
                    if (limit > 0) q = q.limit(limit);
                    List<Map<String, Object>> out = new ArrayList<>();
                    for (Document x : q) out.add(new LinkedHashMap<>(x));
                    return out;
                });
    }

    public long count(String n, Map<String, Object> f) {
        return template.execute(n, collection -> collection.countDocuments(d(f)));
    }

    public void insert(String n, Map<String, Object> x) {
        var document = d(x);
        template.execute(
                n,
                collection -> {
                    collection.insertOne(document);
                    return null;
                });
        // The Node driver adds the generated BSON identity to the inserted object.
        // Several existing HTTP responses expose that same object.
        x.put("_id", document.get("_id"));
    }

    public long update(
            String n, Map<String, Object> f, Map<String, Object> u, boolean many, boolean upsert) {
        var o = new UpdateOptions().upsert(upsert);
        var r =
                template.execute(
                        n,
                        collection ->
                                many
                                        ? collection.updateMany(d(f), d(u), o)
                                        : collection.updateOne(d(f), d(u), o));
        return r.getModifiedCount() + (r.getUpsertedId() == null ? 0 : 1);
    }

    public long delete(String n, Map<String, Object> f, boolean many) {
        return template.execute(
                        n,
                        collection ->
                                many ? collection.deleteMany(d(f)) : collection.deleteOne(d(f)))
                .getDeletedCount();
    }

    public List<Map<String, Object>> aggregate(String n, List<Map<String, Object>> p) {
        var stages = p.stream().map(this::d).toList();
        return template.execute(
                n,
                collection -> {
                    List<Map<String, Object>> out = new ArrayList<>();
                    for (Document x : collection.aggregate(stages)) out.add(new LinkedHashMap<>(x));
                    return out;
                });
    }

    public void close() {
        client.close();
    }
}
