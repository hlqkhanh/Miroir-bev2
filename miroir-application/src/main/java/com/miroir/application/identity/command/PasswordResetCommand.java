package com.miroir.application.identity.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record PasswordResetCommand(
        String email, String accountType, String otp, String newPassword) {}
