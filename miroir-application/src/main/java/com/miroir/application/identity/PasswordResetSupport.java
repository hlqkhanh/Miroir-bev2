package com.miroir.application.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;

public final class PasswordResetSupport {

    private final PasswordResetCommands commands;

    public PasswordResetSupport(PasswordResetCommands commands) {
        this.commands = commands;
    }

    private String email(com.miroir.application.identity.command.PasswordResetCommand b) {
        return str(b.email()).trim().toLowerCase(Locale.ROOT);
    }

    private String type(com.miroir.application.identity.command.PasswordResetCommand b) {
        return "shop_owner".equals(str(b.accountType())) ? "shop_owner" : "user";
    }

    public Map<String, Object> request(
            com.miroir.application.identity.command.PasswordResetCommand inputCommand) {
        var b = inputCommand;
        long cooldown =
                new com.miroir.application.identity.usecase.RequestPasswordResetUseCase(commands)
                        .execute(email(b), type(b));
        return m(
                "success",
                true,
                "message",
                "If an active account exists for this email, a reset code has been sent.",
                "cooldownSeconds",
                cooldown);
    }

    public Map<String, Object> verify(
            com.miroir.application.identity.command.PasswordResetCommand inputCommand) {
        var b = inputCommand;
        new com.miroir.application.identity.usecase.VerifyResetCodeUseCase(commands)
                .execute(email(b), type(b), str(b.otp()));
        return m("success", true, "message", "Code verified. You can now set a new password.");
    }

    public Map<String, Object> confirm(
            com.miroir.application.identity.command.PasswordResetCommand inputCommand) {
        var b = inputCommand;
        new com.miroir.application.identity.usecase.ConfirmResetPasswordUseCase(commands)
                .execute(email(b), type(b), str(b.otp()), str(b.newPassword()));
        return m("success", true, "message", "Password updated. You can now sign in.");
    }
}
