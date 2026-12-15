package com.miroir.application.styling;

import java.util.Date;

public interface TryOnReconciliationPort {
    void reconcile(String taskId, Date now);
}
