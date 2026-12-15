package com.miroir.application.notification;

import com.miroir.domain.notification.*;
import java.time.Instant;
import java.util.*;

public final class NotificationSupport {
    private final NotificationRepository notifications;
    private final NotificationDocumentsPort documents;

    public NotificationSupport(
            NotificationRepository notifications, NotificationDocumentsPort documents) {
        this.notifications = notifications;
        this.documents = documents;
    }

    public Map<String, Object> create(
            String audience,
            String actor,
            String type,
            String title,
            String message,
            String order,
            String dispute) {
        return documents.insert(
                new Notification(
                        new Notification.State(
                                UUID.randomUUID().toString(),
                                audience,
                                actor,
                                type,
                                title,
                                message,
                                order,
                                dispute,
                                Instant.now(),
                                null)));
    }

    public Map<String, Object> list(String audience, String actor, int limit) {
        return documents.list(audience, actor, limit);
    }

    public Map<String, Object> read(String audience, String actor, String id) {
        new com.miroir.application.notification.usecase.ReadNotificationUseCase(notifications)
                .execute(id, audience, actor);
        return documents.document(id);
    }
}
