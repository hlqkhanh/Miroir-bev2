package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class ConfirmReturnRefundUseCase {
    private final ReturnCommandContext commands;

    public ConfirmReturnRefundUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(
            String id, String owner, String note, boolean proof, java.time.Instant now) {
        return commands.owner(id, owner, r -> r.refund(owner, note, proof, now));
    }
}
