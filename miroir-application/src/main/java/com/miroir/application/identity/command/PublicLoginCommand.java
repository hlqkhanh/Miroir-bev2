package com.miroir.application.identity.command;

/** Selects an account to authenticate; this input never grants permissions. */
public record PublicLoginCommand(
        String email,
        String password,
        String accountType
) {}
