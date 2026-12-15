package com.miroir.application.conversation.usecase;

import com.miroir.application.conversation.ChatMessagePort;
import com.miroir.application.shared.*;
import com.miroir.domain.conversation.model.ChatMessage;
import com.miroir.domain.conversation.repository.ConversationRepository;

import java.util.Map;

public class SendChatMessageUseCase {

    public record Result(String messageId, boolean duplicate) {}

    private final ConversationRepository conversations;

    private final ChatMessagePort messages;

    public SendChatMessageUseCase(ConversationRepository conversations, ChatMessagePort messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Result execute(ChatMessage message, Map<String, Object> presentation) {
        return DomainFailures.translate(
                () -> {
                    var root =
                            conversations
                                    .findById(message.conversationId())
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Conversation was not found."));
                    root.requireParticipant(message.sender());
                    var existing =
                            messages.duplicate(
                                    message.conversationId(),
                                    message.sender().type(),
                                    message.clientMessageId());
                    if (existing.isPresent()) return new Result(existing.get(), true);
                    root.append(message);
                    messages.insert(message, presentation);
                    conversations.save(root);
                    return new Result(message.id(), false);
                });
    }
}
