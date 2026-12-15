package com.miroir.application.commerce;

import com.miroir.domain.commerce.model.TransferOverdueNotice;
import java.time.Instant;
import java.util.*;

public interface OrderMaintenancePort {
    List<String> expiredOrderIds(Instant now);

    List<String> overdueTransferIds(Instant now);

    Optional<TransferOverdueNotice> transferNotice(String id);

    boolean claimTransferNotice(TransferOverdueNotice notice, Instant now);
}
