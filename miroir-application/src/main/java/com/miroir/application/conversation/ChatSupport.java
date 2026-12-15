package com.miroir.application.conversation;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.media.MediaPort;
import com.miroir.application.shared.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

public final class ChatSupport {

    private final ReadStore store;

    private final ConversationOpeningPort openings;

    private final IdentitySupport identity;

    private final JsonPort json;

    private final MediaPort media;

    private final RealtimePort realtime;

    private final com.miroir.application.conversation.usecase.SendChatMessageUseCase sendMessage;

    private final com.miroir.application.conversation.usecase.ReadConversationUseCase
            readConversation;

    public ChatSupport(
            ReadStore s,
            IdentitySupport i,
            JsonPort j,
            MediaPort m,
            RealtimePort r,
            ConversationOpeningPort openings,
            com.miroir.application.conversation.usecase.SendChatMessageUseCase
                    transactionalSendChatMessageUseCase,
            com.miroir.application.conversation.usecase.ReadConversationUseCase
                    transactionalReadConversationUseCase) {
        this.openings = openings;
        sendMessage = transactionalSendChatMessageUseCase;
        readConversation = transactionalReadConversationUseCase;
        store = s;
        identity = i;
        json = j;
        media = m;
        realtime = r;
    }

    public record Actor(String type, String id, String shopId) {}

    public Actor actor(String type, String token) {
        var account = identity.authenticate(token, type, false);
        return actorForAccount(type, account.id());
    }

    public Actor actorForAccount(String type, String id) {
        return new Actor(type, id, "shop".equals(type) ? identity.ownerShopId(id) : null);
    }

    private Map<String, Object> filter(Actor a) {
        return "user".equals(a.type()) ? m("userId", a.id()) : m("shopId", a.shopId());
    }

    private Map<String, Object> scoped(Actor a, String id) {
        var f = filter(a);
        f.put("id", id);
        var c = store.one("chat_conversations", f);
        require(c != null, 404, "Conversation was not found.");
        return c;
    }

    public Map<String, Object> dto(Map<String, Object> c, Actor a) {
        return m(
                "id",
                c.get("id"),
                "userId",
                c.get("userId"),
                "shopId",
                c.get("shopId"),
                "counterpart",
                c.get("user".equals(a.type()) ? "shopSnapshot" : "userSnapshot"),
                "lastMessage",
                c.get("lastMessage"),
                "lastMessageAt",
                c.get("lastMessageAt"),
                "unreadCount",
                number(c.get("user".equals(a.type()) ? "userUnreadCount" : "shopUnreadCount")),
                "userLastReadAt",
                c.get("userLastReadAt"),
                "shopLastReadAt",
                c.get("shopLastReadAt"),
                "createdAt",
                c.get("createdAt"),
                "updatedAt",
                c.get("updatedAt"));
    }

    private Map<String, Object> cursor(Object v) {
        if (str(v).isBlank()) return m();
        try {
            return json.decode(
                    new String(Base64.getUrlDecoder().decode(str(v)), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ApiFailure(400, "Invalid pagination cursor.");
        }
    }

    private String encode(Map<String, Object> c) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(json.encode(c).getBytes(StandardCharsets.UTF_8));
    }

    private int limit(Object value, int fallback, int max) {
        long n = number(value);
        return (int) Math.min(max, Math.max(1, n == 0 ? fallback : n));
    }

    private void before(Map<String, Object> q, Map<String, Object> c, String field) {
        if (!text(c, field).isBlank() && !text(c, "id").isBlank()) {
            Date date;
            try {
                date = Date.from(Instant.parse(text(c, field)));
            } catch (Exception e) {
                throw new ApiFailure(400, "Invalid pagination cursor.");
            }
            q.put(
                    "$or",
                    List.of(m(field, m("$lt", date)), m(field, date, "id", m("$lt", c.get("id")))));
        }
    }

    public long unread(Actor a) {
        return store.find("chat_conversations", filter(a), m(), 0, 0).stream()
                .mapToLong(
                        c ->
                                number(
                                        c.get(
                                                "user".equals(a.type())
                                                        ? "userUnreadCount"
                                                        : "shopUnreadCount")))
                .sum();
    }

    public Map<String, Object> open(
            Actor a,
            com.miroir.application.conversation.command.OpenConversationCommand inputCommand) {
        Map<String, Object> shop;
        String userId;
        if ("user".equals(a.type())) {
            userId = a.id();
            boolean hasShop = !str(inputCommand.shopId()).isBlank(),
                    hasOrder = !str(inputCommand.orderId()).isBlank();
            require(hasShop != hasOrder, 400, "Provide exactly one of shopId or orderId.");
            if (hasOrder) {
                var o =
                        store.one(
                                "orders",
                                m("id", str(inputCommand.orderId()).trim(), "userId", userId));
                require(o != null, 404, "Order was not found.");
                shop = store.one("shops", m("id", o.get("shopId")));
                require(shop != null, 404, "Shop was not found.");
            } else {
                shop =
                        store.one(
                                "shops",
                                m("id", str(inputCommand.shopId()).trim(), "status", "active"));
                require(shop != null, 404, "Active shop was not found.");
            }
        } else {
            require(!str(inputCommand.orderId()).isBlank(), 400, "orderId is required.");
            shop = identity.ownerShop(a.id());
            var o =
                    store.one(
                            "orders",
                            m("id", str(inputCommand.orderId()).trim(), "shopId", shop.get("id")));
            require(o != null, 404, "Order was not found.");
            userId = text(o, "userId");
        }
        var user = store.one("users", m("id", userId, "status", "active"));
        require(user != null, 404, "Customer account was not found.");
        Date now = now();
        var seed =
                m(
                        "id",
                        id(),
                        "userId",
                        userId,
                        "shopId",
                        shop.get("id"),
                        "userSnapshot",
                        m(
                                "id",
                                userId,
                                "name",
                                text(user, "name").isBlank() ? "Customer" : user.get("name")),
                        "shopSnapshot",
                        m(
                                "id",
                                shop.get("id"),
                                "name",
                                shop.get("name"),
                                "logoUrl",
                                shop.getOrDefault("logoUrl", ""),
                                "slug",
                                shop.getOrDefault("slug", "")),
                        "lastMessage",
                        null,
                        "lastMessageAt",
                        null,
                        "userUnreadCount",
                        0,
                        "shopUnreadCount",
                        0,
                        "userLastReadAt",
                        null,
                        "shopLastReadAt",
                        null,
                        "createdAt",
                        now,
                        "updatedAt",
                        now);
        var f = m("userId", userId, "shopId", shop.get("id"));
        return dto(
                new com.miroir.application.conversation.usecase.OpenConversationUseCase(openings)
                        .execute(
                                new com.miroir.domain.conversation.model.ChatParticipant(
                                        a.type(), a.id(), a.shopId()),
                                new com.miroir.domain.conversation.model.Conversation.State(
                                        text(seed, "id"), userId, text(shop, "id"), 0, 0),
                                seed),
                a);
    }

    public Map<String, Object> conversations(
            Actor a, com.miroir.application.conversation.query.ConversationPageQuery inputQuery) {
        var q = inputQuery;
        int limit = limit(str(q.limit()), 20, 50);
        var f = filter(a);
        f.put("lastMessageAt", m("$ne", null));
        before(f, cursor(str(q.cursor())), "lastMessageAt");
        var rows =
                store.find("chat_conversations", f, m("lastMessageAt", -1, "id", -1), 0, limit + 1);
        boolean more = rows.size() > limit;
        var page = rows.subList(0, Math.min(limit, rows.size()));
        return m(
                "conversations",
                page.stream().map(c -> dto(c, a)).toList(),
                "totalUnread",
                unread(a),
                "nextCursor",
                more ? encode(pick(page.getLast(), "lastMessageAt", "id")) : null);
    }

    public Map<String, Object> messages(
            Actor a,
            String id,
            com.miroir.application.conversation.query.ConversationPageQuery inputQuery) {
        var q = inputQuery;
        scoped(a, id);
        int limit = limit(str(q.limit()), 30, 100);
        var f = m("conversationId", id);
        before(f, cursor(str(q.before())), "createdAt");
        var rows = store.find("chat_messages", f, m("createdAt", -1, "id", -1), 0, limit + 1);
        boolean more = rows.size() > limit;
        var page = new ArrayList<>(rows.subList(0, Math.min(limit, rows.size())));
        String next = more ? encode(pick(page.getLast(), "createdAt", "id")) : null;
        Collections.reverse(page);
        return m("messages", page, "nextCursor", next);
    }

    private Map<String, Object> context(
            Actor a,
            Map<String, Object> c,
            com.miroir.application.conversation.command.SendMessageCommand b) {
        String type = str(b.contextType()).trim(), id = str(b.contextId()).trim();
        if (type.isEmpty() && id.isEmpty()) return null;
        require(
                !type.isEmpty() && !id.isEmpty(),
                400,
                "contextType and contextId must be provided together.");
        if ("product".equals(type)) {
            var f = m("id", id, "shopId", c.get("shopId"));
            if ("user".equals(a.type())) f.put("status", "published");
            var p = store.one("products", f);
            require(p != null, 404, "Product context is not available.");
            return m(
                    "type",
                    "product",
                    "productId",
                    p.get("id"),
                    "name",
                    p.get("name"),
                    "imageUrl",
                    p.getOrDefault("imageUrl", ""),
                    "price",
                    number(p.get("price")),
                    "shopId",
                    p.get("shopId"));
        }
        if ("order".equals(type)) {
            var o =
                    store.one(
                            "orders",
                            m("id", id, "userId", c.get("userId"), "shopId", c.get("shopId")));
            require(o != null, 404, "Order context is not available.");
            var items = docs(o.get("items"));
            return m(
                    "type",
                    "order",
                    "orderId",
                    o.get("id"),
                    "orderCode",
                    o.get("orderCode"),
                    "orderStatus",
                    o.get("orderStatus"),
                    "total",
                    number(o.get("total")),
                    "imageUrl",
                    items.isEmpty() ? "" : items.getFirst().getOrDefault("imageUrl", ""),
                    "itemCount",
                    items.size(),
                    "shopId",
                    o.get("shopId"));
        }
        throw new ApiFailure(400, "contextType must be product or order.");
    }

    private void cleanup(List<Map<String, Object>> images) {
        for (var image : images)
            try {
                media.delete(text(image, "publicId"));
            } catch (RuntimeException ignored) {
            }
    }

    public Map<String, Object> send(
            Actor a,
            String conversationId,
            com.miroir.application.conversation.command.SendMessageCommand inputCommand,
            List<UseCaseRequest.Upload> files) {
        var b = inputCommand;
        String text = str(b.text()).trim(), clientId = str(b.clientMessageId()).trim();
        DomainFailures.translate(
                () -> {
                    com.miroir.domain.conversation.model.ChatMessage.validate(
                            text,
                            clientId,
                            files.size(),
                            !str(b.contextType()).isBlank() || !str(b.contextId()).isBlank());
                    return null;
                });
        var c = scoped(a, conversationId);
        var duplicateFilter =
                m(
                        "conversationId",
                        conversationId,
                        "senderType",
                        a.type(),
                        "clientMessageId",
                        clientId);
        var duplicate = store.one("chat_messages", duplicateFilter);
        if (duplicate != null)
            return m("message", duplicate, "conversation", dto(c, a), "duplicate", true);
        var context = context(a, c, b);
        List<Map<String, Object>> images = new ArrayList<>();
        try {
            for (var file : files) {
                var image = media.upload(file);
                images.add(
                        m(
                                "url",
                                image.url(),
                                "publicId",
                                image.publicId(),
                                "mimeType",
                                file.contentType(),
                                "width",
                                image.width(),
                                "height",
                                image.height(),
                                "bytes",
                                image.bytesOrDefault(file.bytes().length)));
            }
        } catch (RuntimeException e) {
            cleanup(images);
            throw e;
        }
        Date now = now();
        var message =
                m(
                        "id",
                        id(),
                        "conversationId",
                        conversationId,
                        "senderType",
                        a.type(),
                        "senderId",
                        a.id(),
                        "text",
                        text,
                        "images",
                        images,
                        "context",
                        context,
                        "clientMessageId",
                        clientId,
                        "createdAt",
                        now);
        Map<String, Object> saved;
        try {
            var root =
                    new com.miroir.domain.conversation.model.ChatMessage(
                            text(message, "id"),
                            conversationId,
                            new com.miroir.domain.conversation.model.ChatParticipant(
                                    a.type(), a.id(), a.shopId()),
                            text,
                            clientId,
                            images.size(),
                            context == null ? null : text(context, "type"),
                            context == null
                                    ? null
                                    : str(
                                            context.get(
                                                    "product".equals(context.get("type"))
                                                            ? "name"
                                                            : "orderCode")),
                            now.toInstant());
            var result = sendMessage.execute(root, message);
            saved =
                    m(
                            "duplicate",
                            result.duplicate(),
                            "message",
                            store.one("chat_messages", m("id", result.messageId())),
                            "conversation",
                            store.one("chat_conversations", m("id", conversationId)));
        } catch (RuntimeException e) {
            cleanup(images);
            if (e.getMessage() != null && e.getMessage().contains("E11000")) {
                var existing = store.one("chat_messages", duplicateFilter);
                if (existing != null)
                    return m(
                            "message",
                            existing,
                            "conversation",
                            dto(scoped(a, conversationId), a),
                            "duplicate",
                            true);
            }
            throw e;
        }
        var conversation = obj(saved.get("conversation"));
        if (yes(saved.get("duplicate"))) cleanup(images);
        else emit(conversation, message, null);
        return m(
                "message",
                saved.get("message"),
                "conversation",
                dto(conversation, a),
                "duplicate",
                saved.get("duplicate"));
    }

    private void emit(
            Map<String, Object> c, Map<String, Object> message, Map<String, Object> read) {
        for (var a :
                List.of(
                        new Actor("user", text(c, "userId"), null),
                        new Actor("shop", null, text(c, "shopId")))) {
            String room = "user".equals(a.type()) ? "user:" + a.id() : "shop:" + a.shopId();
            if (message != null)
                realtime.emit(
                        room,
                        "chat:message.created",
                        m("conversationId", c.get("id"), "message", message));
            realtime.emit(room, "chat:conversation.updated", m("conversation", dto(c, a)));
            if (read != null) realtime.emit(room, "chat:read", read);
            realtime.emit(room, "chat:unread.updated", m("totalUnread", unread(a)));
        }
    }

    public Map<String, Object> read(Actor a, String id) {
        Date now = now();
        readConversation.execute(
                id,
                new com.miroir.domain.conversation.model.ChatParticipant(
                        a.type(), a.id(), a.shopId()),
                now.toInstant());
        var c = store.one("chat_conversations", m("id", id));
        emit(c, null, m("conversationId", id, "readerType", a.type(), "readThroughAt", now));
        return dto(c, a);
    }
}
