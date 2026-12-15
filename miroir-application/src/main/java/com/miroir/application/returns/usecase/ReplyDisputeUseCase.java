package com.miroir.application.returns.usecase;

import com.miroir.application.returns.DisputeCommandContext;
import com.miroir.domain.returns.model.Dispute;

public final class ReplyDisputeUseCase {
    private final DisputeCommandContext commands;

    public ReplyDisputeUseCase(DisputeCommandContext commands) {
        this.commands = commands;
    }

    public Dispute execute(String id, Dispute.Message message) {
        return commands.execute(
                id, message.actorType(), message.actorId(), false, r -> r.reply(message));
    }
}
