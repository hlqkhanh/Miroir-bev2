package com.miroir.application.identity.usecase;

import com.miroir.application.identity.PasswordResetCommands;

public final class ConfirmResetPasswordUseCase {
    private final PasswordResetCommands commands;

    public ConfirmResetPasswordUseCase(PasswordResetCommands commands) {
        this.commands = commands;
    }

    public void execute(String email, String type, String code, String password) {
        commands.confirm(email, type, code, password);
    }
}
