package com.miroir.application.styling;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.media.*;
import com.miroir.application.shared.*;
import com.miroir.domain.styling.TryOnPolicy;

import java.util.*;

public final class TryOnSupport implements TryOnReconciliationPort {

    private final ReadStore store;

    private final com.miroir.application.reporting.AnalyticsProjectionPort projections;

    private final TryOnTaskOutcomePort outcomes;

    private final MediaPort media;

    private final BinaryHttpPort binary;

    private final TryOnGateway gateway;

    private final CatalogSupport catalog;

    private final BillingSupport billing;

    public TryOnSupport(
            ReadStore s,
            MediaPort m,
            BinaryHttpPort b,
            TryOnGateway g,
            CatalogSupport c,
            BillingSupport billing,
            TryOnTaskOutcomePort outcomes,
            com.miroir.application.reporting.AnalyticsProjectionPort projections) {
        this.projections = projections;
        this.outcomes = outcomes;
        store = s;
        media = m;
        binary = b;
        gateway = g;
        catalog = c;
        this.billing = billing;
    }

    private Map<String, Object> upload(com.miroir.application.styling.command.TryOnUploads files) {
        var images = m();
        if (files.modelImage() != null)
            images.put("model_input", media.upload(files.modelImage()).url());
        if (files.dressImage() != null)
            images.put("dress_input", media.upload(files.dressImage()).url());
        if (files.upperImage() != null)
            images.put("upper_input", media.upload(files.upperImage()).url());
        if (files.lowerImage() != null)
            images.put("lower_input", media.upload(files.lowerImage()).url());
        return images;
    }

    private String taskId(Map<String, Object> r) {
        for (Object v : List.of(obj(r.get("data")), r)) {
            var d = obj(v);
            for (String k : List.of("task_id", "id")) if (!text(d, k).isBlank()) return text(d, k);
        }
        throw new ApiFailure(502, "Try-on provider did not return a task id.");
    }

    public Map<String, Object> create(
            String userId,
            String kind,
            com.miroir.application.styling.command.TryOnCommand inputCommand,
            com.miroir.application.styling.command.TryOnUploads uploads) {
        var files = uploads;
        var b = inputCommand;
        String type = str(b.tryOnType());
        if ("catalog".equals(kind)) return catalog(userId, b, files);
        if ("public".equals(kind))
            require(files.modelImage() != null, 400, "Model image is required.");
        require(
                java.util.Arrays.asList("dress", "upper_lower").contains(type),
                400,
                "tryOnType must be either 'dress' or 'upper_lower'.");
        boolean dress = files.dressImage() != null,
                upper = files.upperImage() != null,
                lower = files.lowerImage() != null;
        require(
                !"dress".equals(type) || dress,
                400,
                "dressImage is required when tryOnType is 'dress'.");
        require(
                !"upper_lower".equals(type) || upper || lower,
                400,
                "At least one of upperImage or lowerImage is required for upper_lower try-on.");
        if ("public".equals(kind))
            require(
                    !dress || (!upper && !lower),
                    400,
                    "dressImage cannot be sent together with upperImage or lowerImage.");
        var images = upload(files);
        if ("custom".equals(kind) && text(images, "model_input").isBlank()) {
            var user = store.one("users", m("id", userId));
            images.put("model_input", at(user, "profile.modelImageUrl"));
        }
        require(
                !text(images, "model_input").isBlank(),
                400,
                "Upload a model image or save one in your profile before trying on.");
        String id = taskId(gateway.create(type, TryOnPolicy.batch(str(b.batchSize())), images));
        var result =
                m(
                        "success",
                        true,
                        "taskId",
                        id,
                        "message",
                        "custom".equals(kind)
                                ? "Custom try-on task created successfully"
                                : "Try-on task created successfully");
        if ("custom".equals(kind)) result.put("tryOnType", type);
        return result;
    }

    private Map<String, Object> catalog(
            String userId,
            com.miroir.application.styling.command.TryOnCommand b,
            com.miroir.application.styling.command.TryOnUploads files) {
        String productId = str(b.productId());
        require(!productId.isBlank(), 400, "productId is required.");
        var user = store.one("users", m("id", userId));
        var product = catalog.product(productId);
        catalog.eligibleShop(text(product, "shopId"));
        billing.assertTryOn(text(product, "shopId"));
        String model = str(at(user, "profile.modelImageUrl"));
        var uploaded = (files.modelImage() != null ? files.modelImage() : files.image());
        if (uploaded != null) model = str(media.upload(uploaded).url());
        require(
                !model.isBlank(),
                400,
                "Upload a model image or save one in your profile before trying on.");
        require(
                !text(product, "imageUrl").isBlank(),
                400,
                "Selected product does not have an imageUrl.");
        String garment =
                str(
                        media.upload(
                                        binary.download(
                                                text(product, "imageUrl"), productId + ".jpg", 30))
                                .url());
        String category = text(product, "category") + " " + text(product, "name");
        boolean lower = TryOnPolicy.lower(category), dress = !lower && TryOnPolicy.dress(category);
        String type = dress ? "dress" : "upper_lower";
        var images =
                m(
                        "model_input",
                        model,
                        dress ? "dress_input" : lower ? "lower_input" : "upper_input",
                        garment);
        String id = taskId(gateway.create(type, TryOnPolicy.batch(str(b.batchSize())), images));
        billing.registerTask(id, text(product, "shopId"), productId, userId);
        projections.appendShopEvent(
                m(
                        "id",
                        id(),
                        "eventType",
                        "tryon_started",
                        "shopId",
                        product.get("shopId"),
                        "productId",
                        productId,
                        "userId",
                        userId,
                        "metadata",
                        m(
                                "taskId",
                                id,
                                "tryOnType",
                                type,
                                "source",
                                "catalog_tryon",
                                "profile",
                                m(
                                        "gender",
                                        str(at(user, "profile.gender")),
                                        "bodyShape",
                                        str(at(user, "profile.bodyShape")),
                                        "skinTone",
                                        str(at(user, "profile.skinTone")),
                                        "stylePreferences",
                                        at(user, "profile.stylePreferences") instanceof List<?>
                                                ? at(user, "profile.stylePreferences")
                                                : List.of()),
                                "productStyleTags",
                                product.getOrDefault("styleTags", List.of()),
                                "productColors",
                                product.getOrDefault("colors", List.of())),
                        "createdAt",
                        now()));
        return m(
                "success",
                true,
                "taskId",
                id,
                "productId",
                productId,
                "tryOnType",
                type,
                "message",
                "Catalog try-on task created successfully");
    }

    public Map<String, Object> status(String taskId) {
        try {
            var response = gateway.status(taskId);
            var raw =
                    response.get("data") instanceof Map<?, ?>
                            ? obj(response.get("data"))
                            : response;
            String status = text(raw, "status").isBlank() ? "pending" : text(raw, "status");
            if ("failed".equals(status)) {
                var error = copy(obj(raw.get("error")));
                if (text(error, "message").isBlank())
                    error.put(
                            "message",
                            raw.getOrDefault(
                                    "message",
                                    raw.getOrDefault("error_message", "Task failed to complete.")));
                var result =
                        m(
                                "success",
                                false,
                                "status",
                                "failed",
                                "errorMessage",
                                TryOnPolicy.failure(error),
                                "taskId",
                                taskId,
                                "raw",
                                raw);
                if (error.containsKey("code")) result.put("providerErrorCode", error.get("code"));
                return result;
            }
            String url = "completed".equals(status) ? TryOnPolicy.url(raw.get("output")) : null;
            if ("completed".equals(status))
                billing.settleTask(taskId, TryOnPolicy.urls(raw.get("output")).size());
            return m("success", true, "status", status, "resultUrl", url, "raw", raw);
        } catch (TryOnFailure e) {
            if (e.status() == 503 || "PIAPI_UNAVAILABLE".equals(e.code()))
                return m(
                        "success",
                        true,
                        "status",
                        "pending",
                        "message",
                        "Dịch vụ AI đang kết nối, tiếp tục lấy kết quả...");
            throw e;
        }
    }

    public void reconcile(String id, Date now) {
        try {
            var response = gateway.status(id);
            var raw =
                    response.get("data") instanceof Map<?, ?>
                            ? obj(response.get("data"))
                            : response;
            if ("completed".equals(raw.get("status"))) {
                int count = TryOnPolicy.urls(raw.get("output")).size();
                if (count > 0) billing.settleTask(id, count);
                else
                    outcomes.record(
                            new com.miroir.domain.billing.model.TryOnTaskOutcome(
                                    id,
                                    now.toInstant(),
                                    com.miroir.domain.billing.model.TryOnTaskOutcome.Reason
                                            .COMPLETED_WITHOUT_IMAGES),
                            null);
            } else if ("failed".equals(raw.get("status")))
                outcomes.record(
                        new com.miroir.domain.billing.model.TryOnTaskOutcome(
                                id,
                                now.toInstant(),
                                com.miroir.domain.billing.model.TryOnTaskOutcome.Reason
                                        .PROVIDER_FAILED),
                        raw.get("error"));
        } catch (TryOnFailure e) {
            if (!"TRYON_ACCOUNT_CHANGED".equals(e.code())) throw e;
            outcomes.record(
                    new com.miroir.domain.billing.model.TryOnTaskOutcome(
                            id,
                            now.toInstant(),
                            com.miroir.domain.billing.model.TryOnTaskOutcome.Reason
                                    .ACCOUNT_CHANGED),
                    m("code", e.code(), "message", e.getMessage()));
        }
    }
}
