package com.miroir.infrastructure.catalog;

import com.miroir.application.catalog.AiUpdateWorkPort;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class MongoAiUpdateWorkAdapter implements AiUpdateWorkPort {
    private final MongoTemplate mongo;

    public MongoAiUpdateWorkAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Optional<Work> claim(Instant now) {
        var due = new Criteria().orOperator(
                Criteria.where("status").is("pending"),
                new Criteria().andOperator(Criteria.where("status").is("processing"),
                        Criteria.where("workerLeaseUntil").lt(Date.from(now))));
        var query = Query.query(new Criteria().andOperator(
                Criteria.where("executionMode").is("worker"), due));
        String token = UUID.randomUUID().toString();
        var update = new Update().set("status", "processing").set("workerToken", token)
                .set("workerLeaseUntil", Date.from(now.plusSeconds(600)));
        var job = mongo.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                Document.class, "ai_update_jobs");
        if (job == null) return Optional.empty();
        return Optional.of(new Work(job.getString("id"), job.getList("productIds", String.class, List.of()), token));
    }

    public boolean renew(Work work, Instant now) {
        var query = Query.query(Criteria.where("id").is(work.jobId()).and("workerToken").is(work.token())
                .and("status").is("processing").and("workerLeaseUntil").gt(Date.from(now)));
        return mongo.updateFirst(query, new Update().set("workerLeaseUntil", Date.from(now.plusSeconds(600))),
                "ai_update_jobs").getMatchedCount() == 1;
    }
}
