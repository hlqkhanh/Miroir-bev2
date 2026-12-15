package com.miroir.application.identity.usecase;

import com.miroir.application.identity.PasswordResetCommands;

public final class RequestPasswordResetUseCase {
    private final PasswordResetCommands commands;

    public RequestPasswordResetUseCase(PasswordResetCommands commands) {
        this.commands = commands;
    }

    public long execute(String email, String type) {
        return commands.request(email, type);
    }
}
