package com.miroir.infrastructure.mongo.commerce;

import com.miroir.application.commerce.OrderEvidencePort;
import com.miroir.application.media.EvidenceImage;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;

import java.time.Instant;
import java.util.*;

public final class MongoOrderEvidenceAdapter implements OrderEvidencePort {
    private final MongoTemplate mongo;

    public MongoOrderEvidenceAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private Query byId(String id) {
        return Query.query(Criteria.where("id").is(id));
    }

    private Document image(EvidenceImage image) {
        return image == null
                ? null
                : new Document("imageUrl", image.imageUrl()).append("publicId", image.publicId());
    }

    public Map<String, Object> paymentProof(String id, PaymentProof proof) {
        var document =
                image(proof.image())
                        .append("uploadedBy", proof.uploadedBy())
                        .append("uploadedAt", Date.from(proof.uploadedAt()));
        mongo.updateFirst(byId(id), new Update().set("paymentProof", document), "orders");
        return new LinkedHashMap<>(document);
    }

    public Map<String, Object> refundProof(String id, RefundProof proof) {
        var order = mongo.findOne(byId(id), Document.class, "orders");
        var document = new Document();
        if (order != null && order.get("refund") instanceof Map<?, ?> previous)
            previous.forEach((key, value) -> document.put((String) key, value));
        document.append("status", "refunded")
                .append("note", proof.note())
                .append("proof", image(proof.proof()))
                .append("handledBy", proof.handledBy())
                .append("refundedAt", Date.from(proof.refundedAt()));
        mongo.updateFirst(byId(id), new Update().set("refund", document), "orders");
        return new LinkedHashMap<>(document);
    }

    public void requestBillingSync(String id, Instant at) {
        mongo.updateFirst(
                byId(id), new Update().set("billingSyncNeededAt", Date.from(at)), "orders");
    }
}
