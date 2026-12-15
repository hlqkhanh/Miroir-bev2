package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class AdminDecideReturnUseCase {
    private final ReturnCommandContext commands;

    public AdminDecideReturnUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(
            String id,
            String admin,
            boolean approved,
            String reason,
            String instructions,
            java.time.Instant now) {
        return commands.admin(
                id, admin, r -> r.adminDecide(admin, approved, reason, instructions, now));
    }
}
