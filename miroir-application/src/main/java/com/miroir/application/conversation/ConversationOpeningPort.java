package com.miroir.application.conversation;

import com.miroir.domain.conversation.model.Conversation;
import java.util.Map;

public interface ConversationOpeningPort {
    Map<String, Object> open(Conversation conversation, Map<String, Object> presentation);
}
