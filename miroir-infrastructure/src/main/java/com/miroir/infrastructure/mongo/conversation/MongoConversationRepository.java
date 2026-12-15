package com.miroir.infrastructure.mongo.conversation;

import static com.miroir.domain.shared.Values.*;
import com.miroir.domain.conversation.model.*;
import com.miroir.domain.conversation.repository.ConversationRepository;
import com.miroir.application.conversation.ChatMessagePort;
import com.miroir.application.shared.Store;
import java.util.*;

public final class MongoConversationRepository
        implements ConversationRepository,
                ChatMessagePort,
                com.miroir.application.conversation.ConversationOpeningPort {
    private final Store store;

    public MongoConversationRepository(Store store) {
        this.store = store;
    }

    public Optional<Conversation> findById(String id) {
        var row = store.one("chat_conversations", m("id", id));
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new Conversation(
                                new Conversation.State(
                                        id,
                                        text(row, "userId"),
                                        text(row, "shopId"),
                                        number(row.get("userUnreadCount")),
                                        number(row.get("shopUnreadCount")))));
    }

    public void save(Conversation root) {
        var patch = m("updatedAt", Date.from(root.changedAt()));
        var update = m("$set", patch);
        if (root.message() != null) {
            var message = root.message();
            var at = Date.from(message.createdAt());
            patch.putAll(
                    m(
                            "lastMessage",
                            m(
                                    "id",
                                    message.id(),
                                    "senderType",
                                    message.sender().type(),
                                    "preview",
                                    message.preview(),
                                    "createdAt",
                                    at),
                            "lastMessageAt",
                            at));
            update.put(
                    "$inc",
                    m(
                            "user".equals(message.sender().type())
                                    ? "shopUnreadCount"
                                    : "userUnreadCount",
                            1));
        }
        if (root.reader() != null) {
            boolean user = "user".equals(root.reader().type());
            patch.put(user ? "userUnreadCount" : "shopUnreadCount", 0);
            patch.put(user ? "userLastReadAt" : "shopLastReadAt", Date.from(root.changedAt()));
        }
        store.update("chat_conversations", m("id", root.id()), update, false, false);
    }

    public Optional<String> duplicate(String conversationId, String senderType, String clientId) {
        var row =
                store.one(
                        "chat_messages",
                        m(
                                "conversationId",
                                conversationId,
                                "senderType",
                                senderType,
                                "clientMessageId",
                                clientId));
        return row == null ? Optional.empty() : Optional.of(text(row, "id"));
    }

    public void insert(ChatMessage message, Map<String, Object> presentation) {
        var document = copy(presentation);
        document.putAll(
                m(
                        "id",
                        message.id(),
                        "conversationId",
                        message.conversationId(),
                        "senderType",
                        message.sender().type(),
                        "senderId",
                        message.sender().id(),
                        "text",
                        message.text(),
                        "clientMessageId",
                        message.clientMessageId(),
                        "createdAt",
                        Date.from(message.createdAt())));
        store.insert("chat_messages", document);
    }

    public Map<String, Object> open(
            com.miroir.domain.conversation.model.Conversation root,
            Map<String, Object> presentation) {
        var state = root.original();
        var seed = copy(presentation);
        seed.putAll(
                m(
                        "id",
                        state.id(),
                        "userId",
                        state.userId(),
                        "shopId",
                        state.shopId(),
                        "userUnreadCount",
                        0,
                        "shopUnreadCount",
                        0));
        var key = m("userId", state.userId(), "shopId", state.shopId());
        store.update("chat_conversations", key, m("$setOnInsert", seed), false, true);
        return store.one("chat_conversations", key);
    }
}
