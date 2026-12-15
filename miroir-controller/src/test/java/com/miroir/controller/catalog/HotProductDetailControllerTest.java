package com.miroir.controller.catalog;

import com.miroir.application.catalog.*;
import com.miroir.application.reporting.AnalyticsProjectionPort;
import com.miroir.application.shared.ReadStore;
import com.miroir.controller.shared.response.ResponseFieldFilter;
import com.miroir.controller.shared.response.ResponseMapper;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

class HotProductDetailControllerTest {
    @Test
    void everyCachedOrCoalescedRequestWritesItsOwnCompleteViewEvent() throws Exception {
        var events = new CopyOnWriteArrayList<Map<String, Object>>();
        var projection = (AnalyticsProjectionPort) Proxy.newProxyInstance(
                AnalyticsProjectionPort.class.getClassLoader(), new Class<?>[]{AnalyticsProjectionPort.class},
                (proxy, method, args) -> {
                    assertEquals("appendShopEvent", method.getName());
                    @SuppressWarnings("unchecked") var event = (Map<String, Object>) args[0];
                    events.add(event);
                    return null;
                });
        var controller = new CatalogController(new CatalogSupport(null), new ResponseMapper(), projection,
                new CatalogReadCache() {
                    public <T> T get(String key, Codec<T> codec, Supplier<T> loader) { throw new AssertionError(); }
                    public <T> T getHotProduct(String id, Codec<T> codec, Supplier<T> loader) {
                        return codec.decode("{\"id\":\"p\",\"category\":\"Top\",\"shop\":{\"id\":\"s\"},\"styleTags\":[\"casual\"],\"colors\":[\"white\"],\"description\":null}");
                    }
                });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var work = new ArrayList<Callable<Void>>();
            for (int i = 0; i < 30; i++) work.add(() -> {
                var response = controller.product("p");
                var json = JsonMapper.builder().filterProvider(ResponseFieldFilter.provider()).build();
                var tree = json.valueToTree(response);
                assertEquals("p", tree.path("result").path("id").asString());
                assertTrue(tree.path("result").path("description").isNull());
                assertFalse(tree.path("result").has("imageUrl"));
                return null;
            });
            for (var result : executor.invokeAll(work)) result.get();
        }
        assertEquals(30, events.size());
        assertEquals(30, events.stream().map(e -> e.get("id")).distinct().count());
        for (var event : events) {
            assertEquals("p", event.get("productId"));
            assertEquals("s", event.get("shopId"));
            assertEquals("product_view", event.get("eventType"));
            assertEquals(m("source", "catalog_product_detail", "category", "Top",
                    "productStyleTags", List.of("casual"), "productColors", List.of("white")), event.get("metadata"));
            assertTrue(event.get("createdAt") instanceof Date);
            assertFalse(event.containsKey("userId"));
        }
    }

    @Test
    void uncachedDetailRetainsResponseShapeAndDoesNotRecordAnUnsuccessfulRead() {
        var product = m("id", "p", "shopId", "s", "category", "Top", "description", null,
                "embedding", List.of(1.0), "styleTags", null, "colors", List.of("white"));
        var store = (ReadStore) Proxy.newProxyInstance(ReadStore.class.getClassLoader(),
                new Class<?>[]{ReadStore.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "one" -> "p".equals(((Map<?, ?>) args[1]).get("id")) ? product : null;
                    case "find" -> "shops".equals(args[0])
                            ? List.of(m("id", "s", "ownerId", "o", "status", "active", "name", "Shop"))
                            : List.of(m("id", "o", "status", "active", "subscription", m(
                                    "status", "active", "planCode", "GROWTH",
                                    "expiresAt", Date.from(java.time.Instant.now().plusSeconds(3600)))));
                    case "aggregate" -> List.of();
                    default -> throw new AssertionError(method.getName());
                });
        var events = new ArrayList<Map<String, Object>>();
        var projection = (AnalyticsProjectionPort) Proxy.newProxyInstance(
                AnalyticsProjectionPort.class.getClassLoader(), new Class<?>[]{AnalyticsProjectionPort.class},
                (proxy, method, args) -> {
                    assertEquals("appendShopEvent", method.getName());
                    @SuppressWarnings("unchecked") var event = (Map<String, Object>) args[0];
                    events.add(event);
                    return null;
                });
        var controller = new CatalogController(new CatalogSupport(store), new ResponseMapper(), projection,
                CatalogReadCache.disabled());
        var json = JsonMapper.builder().filterProvider(ResponseFieldFilter.provider()).build();
        var tree = json.valueToTree(controller.product("p"));
        assertTrue(tree.path("success").asBoolean());
        assertEquals(200, tree.path("code").asInt());
        assertEquals("p", tree.path("result").path("id").asString());
        assertTrue(tree.path("result").path("description").isNull());
        assertTrue(tree.path("result").path("styleTags").isNull());
        assertFalse(tree.path("result").has("embedding"));
        assertFalse(tree.path("result").path("shop").has("displayName"));
        assertEquals(1, events.size());
        assertNull(obj(events.getFirst().get("metadata")).get("productStyleTags"));
        var failure = assertThrows(com.miroir.application.shared.ApiFailure.class,
                () -> controller.product("missing"));
        assertEquals(404, failure.status());
        assertEquals(1, events.size(), "Unsuccessful reads must not create a view");
    }
}
