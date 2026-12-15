package com.miroir.application.returns;

import com.miroir.application.shared.*;
import com.miroir.domain.returns.model.Dispute;
import com.miroir.domain.returns.repository.DisputeRepository;

import java.util.function.Consumer;

public class DisputeCommandContext {

    private final DisputeRepository disputes;

    private final ReturnAccessPort access;

    public DisputeCommandContext(DisputeRepository disputes, ReturnAccessPort access) {
        this.disputes = disputes;
        this.access = access;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Dispute execute(
            String id,
            String role,
            String actor,
            boolean missingAllowed,
            Consumer<Dispute> command) {
        return DomainFailures.translate(
                () -> {
                    var root = disputes.findById(id).orElse(null);
                    if (root == null && missingAllowed) return null;
                    ApiFailure.require(root != null, 404, "Dispute was not found.");
                    if ("admin".equals(role))
                        ApiFailure.require(
                                access.activeAdmin(actor), 403, "Admin access is required.");
                    root.requireParticipant(
                            role, actor, "shop".equals(role) ? access.shopIdForOwner(actor) : null);
                    command.accept(root);
                    disputes.save(root);
                    return root;
                });
    }
}
