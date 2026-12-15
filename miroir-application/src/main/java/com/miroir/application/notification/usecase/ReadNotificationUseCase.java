package com.miroir.application.notification.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.notification.NotificationRepository;
import java.time.Instant;

public final class ReadNotificationUseCase {
    private final NotificationRepository notifications;

    public ReadNotificationUseCase(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    public void execute(String id, String audience, String actor) {
        DomainFailures.translate(
                () -> {
                    var root =
                            notifications
                                    .find(id)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Notification was not found."));
                    root.read(audience, actor, Instant.now());
                    notifications.saveRead(root);
                    return null;
                });
    }
}
