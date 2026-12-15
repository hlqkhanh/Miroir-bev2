package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class EscalateReturnUseCase {
    private final ReturnCommandContext commands;

    public EscalateReturnUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(String id, String user, String message, java.time.Instant now) {
        return commands.customer(id, user, r -> r.escalate(user, message, now));
    }
}
