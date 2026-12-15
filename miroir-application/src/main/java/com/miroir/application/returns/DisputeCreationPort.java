package com.miroir.application.returns;

import com.miroir.domain.returns.model.Dispute;

import java.time.Instant;
import java.util.Map;

public interface DisputeCreationPort {
    void checkRefundOrder(String orderId, String userId, Instant now);

    Map<String, Object> insert(Dispute root, DisputePlacement placement);
}
