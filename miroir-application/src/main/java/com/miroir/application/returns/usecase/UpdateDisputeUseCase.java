package com.miroir.application.returns.usecase;

import com.miroir.application.returns.DisputeCommandContext;
import com.miroir.domain.returns.model.Dispute;
import java.time.Instant;

public final class UpdateDisputeUseCase {
    private final DisputeCommandContext commands;

    public UpdateDisputeUseCase(DisputeCommandContext commands) {
        this.commands = commands;
    }

    public Dispute execute(
            String id,
            String admin,
            String status,
            String resolution,
            Dispute.Message message,
            Instant now,
            boolean optional) {
        return commands.execute(
                id,
                "admin",
                admin,
                optional,
                r -> r.update(status, admin, resolution, message, now));
    }
}
