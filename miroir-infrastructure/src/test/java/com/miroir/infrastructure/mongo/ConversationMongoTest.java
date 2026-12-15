package com.miroir.infrastructure.mongo;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.conversation.usecase.*;
import com.miroir.application.shared.ApiFailure;
import com.miroir.domain.conversation.model.*;
import com.miroir.infrastructure.mongo.conversation.MongoConversationRepository;
import com.mongodb.client.*;
import com.mongodb.client.model.IndexOptions;

import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfEnvironmentVariable(
        named = "MIROIR_TEST_MONGO_URI",
        matches = "mongodb://(127\\.0\\.0\\.1|localhost):.*")
class ConversationMongoTest {

    private MongoStore store;

    private MongoClient client;

    private String database;

    private SendChatMessageUseCase send;

    private ReadConversationUseCase read;

    @BeforeEach
    void setup() {
        String uri = System.getenv("MIROIR_TEST_MONGO_URI");
        database = "miroir_java_test_chat_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        store =
                com.miroir.infrastructure.mongo.TestTransactions.fixture(
                        new MongoStore(uri, database));
        var repository = new MongoConversationRepository(store);

        send =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new SendChatMessageUseCase(repository, repository));
        read =
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new ReadConversationUseCase(repository));
        client.getDatabase(database)
                .getCollection("chat_messages")
                .createIndex(
                        new Document("conversationId", 1)
                                .append("senderType", 1)
                                .append("clientMessageId", 1),
                        new IndexOptions().unique(true));
        store.insert(
                "chat_conversations",
                m(
                        "id",
                        "c",
                        "userId",
                        "u",
                        "shopId",
                        "s",
                        "userUnreadCount",
                        0,
                        "shopUnreadCount",
                        0,
                        "legacySnapshot",
                        m("keep", true)));
    }

    @AfterEach
    void cleanup() {
        if (store != null) store.close();
        if (client != null) {
            assertTrue(database.startsWith("miroir_java_test_chat_"));
            client.getDatabase(database).drop();
            client.close();
        }
    }

    private ChatMessage message(String id, String client) {
        return new ChatMessage(
                id,
                "c",
                new ChatParticipant("user", "u", null),
                "Hello",
                client,
                0,
                null,
                null,
                Instant.now());
    }

    @Test
    void duplicateDoesNotInsertOrIncrementUnreadTwice() {
        var first = send.execute(message("one", "client"), m("images", List.of(), "context", null));
        var again = send.execute(message("two", "client"), m());
        assertFalse(first.duplicate());
        assertTrue(again.duplicate());
        assertEquals("one", again.messageId());
        assertEquals(1, store.count("chat_messages", m()));
        assertEquals(
                1, number(store.one("chat_conversations", m("id", "c")).get("shopUnreadCount")));
        read.execute("c", new ChatParticipant("shop", "owner", "s"), Instant.now());
        var row = store.one("chat_conversations", m("id", "c"));
        assertEquals(0, number(row.get("shopUnreadCount")));
        assertNotNull(row.get("shopLastReadAt"));
        assertEquals(true, at(row, "legacySnapshot.keep"));
    }

    @Test
    void parallelMessagesIncrementUnreadWithoutLosingAnUpdate() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var futures = new ArrayList<Future<?>>();
            for (int i = 0; i < 2; i++) {
                String id = "m" + i;
                futures.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    send.execute(message(id, id), m());
                                    return null;
                                }));
            }
            start.countDown();
            for (var f : futures) f.get(20, TimeUnit.SECONDS);
        }
        assertEquals(2, store.count("chat_messages", m()));
        assertEquals(
                2, number(store.one("chat_conversations", m("id", "c")).get("shopUnreadCount")));
    }

    @Test
    void unrelatedUserCannotSendOrRead() {
        var message =
                new ChatMessage(
                        "bad",
                        "c",
                        new ChatParticipant("user", "other", null),
                        "Hello",
                        "bad",
                        0,
                        null,
                        null,
                        Instant.now());
        assertThrows(ApiFailure.class, () -> send.execute(message, m()));
        assertThrows(
                ApiFailure.class,
                () -> read.execute("c", new ChatParticipant("user", "other", null), Instant.now()));
        assertEquals(0, store.count("chat_messages", m()));
    }
}
