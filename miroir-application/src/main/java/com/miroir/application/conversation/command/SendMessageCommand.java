package com.miroir.application.conversation.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record SendMessageCommand(
        String text, String clientMessageId, String contextType, String contextId) {}
