package com.miroir.application.commerce.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record BuyNowPreviewCommand(List<BuyNowLineInput> items) {}
