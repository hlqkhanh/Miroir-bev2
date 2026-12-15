package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class ReceiveReturnUseCase {
    private final ReturnCommandContext commands;

    public ReceiveReturnUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(String id, String owner, java.time.Instant now) {
        return commands.owner(id, owner, r -> r.receive(owner, now));
    }
}
