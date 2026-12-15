package com.miroir.domain.conversation.repository;

import com.miroir.domain.conversation.model.Conversation;
import java.util.Optional;

public interface ConversationRepository {
    Optional<Conversation> findById(String id);

    void save(Conversation conversation);
}
