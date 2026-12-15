package com.miroir.infrastructure.mongo.notification;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.shared.Store;
import com.miroir.application.notification.NotificationDocumentsPort;
import com.miroir.domain.notification.*;
import java.util.*;
import java.time.Instant;

public final class MongoNotificationRepository
        implements NotificationRepository, NotificationDocumentsPort {
    private final Store store;

    public MongoNotificationRepository(Store store) {
        this.store = store;
    }

    private Instant instant(Object d) {
        return d instanceof Date date ? date.toInstant() : null;
    }

    private String nullable(Map<String, Object> d, String k) {
        return d.get(k) == null ? null : text(d, k);
    }

    public Optional<Notification> find(String id) {
        var row = store.one("notifications", m("id", id));
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new Notification(
                                new Notification.State(
                                        id,
                                        text(row, "audienceType"),
                                        nullable(row, "audienceId"),
                                        text(row, "type"),
                                        nullable(row, "title"),
                                        nullable(row, "message"),
                                        nullable(row, "orderId"),
                                        nullable(row, "disputeId"),
                                        instant(row.get("createdAt")),
                                        instant(row.get("readAt")))));
    }

    public Map<String, Object> insert(Notification root) {
        var s = root.state();
        var row =
                m(
                        "id",
                        s.id(),
                        "audienceType",
                        s.audience(),
                        "audienceId",
                        s.audienceId(),
                        "type",
                        s.type(),
                        "title",
                        s.title(),
                        "message",
                        s.message(),
                        "orderId",
                        s.orderId(),
                        "disputeId",
                        s.disputeId(),
                        "readAt",
                        null,
                        "createdAt",
                        Date.from(s.createdAt()));
        store.insert("notifications", row);
        return row;
    }

    public void saveRead(Notification root) {
        var s = root.state();
        store.update(
                "notifications",
                m("id", s.id(), "audienceType", s.audience(), "audienceId", s.audienceId()),
                m("$set", m("readAt", Date.from(root.readAt()))),
                false,
                false);
    }

    public Map<String, Object> document(String id) {
        return store.one("notifications", m("id", id));
    }

    public Map<String, Object> list(String audience, String actor, int limit) {
        var filter = m("audienceType", audience);
        if (actor != null && !actor.isBlank()) filter.put("audienceId", actor);
        var unread = copy(filter);
        unread.put("readAt", null);
        return m(
                "success",
                true,
                "notifications",
                store.find(
                        "notifications",
                        filter,
                        m("createdAt", -1),
                        0,
                        Math.max(1, Math.min(100, limit))),
                "unreadCount",
                store.count("notifications", unread));
    }
}
