package com.miroir.application.identity.usecase;

import com.miroir.application.identity.PasswordResetCommands;

public final class VerifyResetCodeUseCase {
    private final PasswordResetCommands commands;

    public VerifyResetCodeUseCase(PasswordResetCommands commands) {
        this.commands = commands;
    }

    public void execute(String email, String type, String code) {
        commands.verify(email, type, code);
    }
}
