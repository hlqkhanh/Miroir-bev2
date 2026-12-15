package com.miroir.application.returns.usecase;

import com.miroir.application.returns.DisputeCreationPort;
import com.miroir.application.returns.DisputePlacement;
import com.miroir.application.shared.*;
import com.miroir.domain.returns.model.Dispute;

import java.util.Map;

public class CreateDisputeUseCase {

    private final DisputeCreationPort creation;

    public CreateDisputeUseCase(DisputeCreationPort creation) {
        this.creation = creation;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            Dispute.State state, Dispute.Message message, DisputePlacement placement) {
        return DomainFailures.translate(
                () -> {
                    if ("refund_not_received".equals(state.type()))
                        creation.checkRefundOrder(
                                state.orderId(), state.userId(), state.createdAt());
                    return creation.insert(Dispute.open(state, message), placement);
                });
    }
}
