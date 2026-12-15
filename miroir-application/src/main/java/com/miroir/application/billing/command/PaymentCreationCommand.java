package com.miroir.application.billing.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record PaymentCreationCommand(String planCode, String invoiceId) {}
