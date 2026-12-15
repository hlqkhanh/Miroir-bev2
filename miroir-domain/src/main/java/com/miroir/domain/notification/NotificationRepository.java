package com.miroir.domain.notification;

import java.util.Optional;

public interface NotificationRepository {
    Optional<Notification> find(String id);

    void saveRead(Notification notification);
}
