package com.miroir.application.conversation;

import com.miroir.domain.conversation.model.ChatMessage;
import java.util.Map;
import java.util.Optional;

public interface ChatMessagePort {
    Optional<String> duplicate(String conversationId, String senderType, String clientMessageId);

    void insert(ChatMessage message, Map<String, Object> presentation);
}
