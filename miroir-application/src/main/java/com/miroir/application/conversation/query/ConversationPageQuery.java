package com.miroir.application.conversation.query;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ConversationPageQuery(String limit, String cursor, String before) {}
