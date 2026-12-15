package com.miroir.application.returns.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record DisputeEditCommand(String message, String status, String resolution) {}
