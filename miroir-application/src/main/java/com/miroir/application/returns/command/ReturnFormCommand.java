package com.miroir.application.returns.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ReturnFormCommand(
        String items,
        String reason,
        String reasonCode,
        String bankName,
        String accountNumber,
        String accountHolder,
        String trackingCode,
        String note) {}
