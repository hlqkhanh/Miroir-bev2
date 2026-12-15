package com.miroir.application.returns.usecase;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.returns.ReturnSupport;

import java.util.Map;

public final class RefundReturnUseCase {
    private final ReturnSupport returns;
    private final BillingSupport billing;

    public RefundReturnUseCase(ReturnSupport r, BillingSupport b) {
        returns = r;
        billing = b;
    }

    public Map<String, Object> execute(
            String ownerId,
            String returnId,
            String note,
            com.miroir.application.media.EvidenceImage proof) {
        var returned = returns.refund(ownerId, returnId, note, proof);
        try {
            billing.commission(returned.orderId());
        } catch (RuntimeException e) {
            System.getLogger(getClass().getName())
                    .log(
                            System.Logger.Level.ERROR,
                            "Commission sync deferred: " + e.getClass().getSimpleName());
        }
        return returned.presentation();
    }
}
