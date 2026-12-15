package com.miroir.application.conversation.usecase;

import com.miroir.domain.conversation.model.*;
import com.miroir.application.conversation.ConversationOpeningPort;
import com.miroir.application.shared.DomainFailures;
import java.util.Map;

public final class OpenConversationUseCase {
    private final ConversationOpeningPort conversations;

    public OpenConversationUseCase(ConversationOpeningPort conversations) {
        this.conversations = conversations;
    }

    public Map<String, Object> execute(
            ChatParticipant actor, Conversation.State state, Map<String, Object> presentation) {
        return DomainFailures.translate(
                () -> {
                    var root = new Conversation(state);
                    root.requireParticipant(actor);
                    return conversations.open(root, presentation);
                });
    }
}
