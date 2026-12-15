package com.miroir.application.conversation.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.conversation.model.ChatParticipant;
import com.miroir.domain.conversation.repository.ConversationRepository;

import java.time.Instant;

public class ReadConversationUseCase {

    private final ConversationRepository conversations;

    public ReadConversationUseCase(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, ChatParticipant actor, Instant now) {
        DomainFailures.translate(
                () -> {
                    var root =
                            conversations
                                    .findById(id)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Conversation was not found."));
                    root.markRead(actor, now);
                    conversations.save(root);
                    return null;
                });
    }
}
