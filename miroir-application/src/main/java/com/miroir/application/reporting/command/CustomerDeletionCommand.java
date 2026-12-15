package com.miroir.application.reporting.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record CustomerDeletionCommand(
        List<String> ids, String id, List<String> emails, String email) {}
