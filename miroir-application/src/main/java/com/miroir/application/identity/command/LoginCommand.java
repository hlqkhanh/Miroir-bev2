package com.miroir.application.identity.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record LoginCommand(String email, String password) {}
