package com.miroir.application.notification;

import com.miroir.domain.notification.Notification;
import java.util.Map;

public interface NotificationDocumentsPort {
    Map<String, Object> insert(Notification notification);

    Map<String, Object> document(String id);

    Map<String, Object> list(String audience, String actor, int limit);
}
