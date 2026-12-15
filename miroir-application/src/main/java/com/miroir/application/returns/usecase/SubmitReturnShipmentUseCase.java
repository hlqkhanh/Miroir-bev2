package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnCommandContext;
import com.miroir.domain.returns.model.ReturnRequest;

public final class SubmitReturnShipmentUseCase {
    private final ReturnCommandContext commands;

    public SubmitReturnShipmentUseCase(ReturnCommandContext commands) {
        this.commands = commands;
    }

    public ReturnRequest execute(
            String id, String user, String tracking, int imageCount, java.time.Instant now) {
        return commands.customer(id, user, r -> r.ship(user, tracking, imageCount, now));
    }
}
