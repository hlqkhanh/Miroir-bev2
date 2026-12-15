package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class DecideReturnUseCase {
    private final ReturnCommandContext commands;

    public DecideReturnUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(
            String id,
            String owner,
            boolean approved,
            String reason,
            String instructions,
            java.time.Instant now) {
        return commands.owner(id, owner, r -> r.decide(owner, approved, reason, instructions, now));
    }
}
