package com.miroir.application.conversation.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record OpenConversationCommand(
        String shopId, String userId, String orderId, String contextType, String contextId) {}
