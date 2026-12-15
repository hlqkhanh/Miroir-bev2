package com.miroir.controller;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.application.identity.command.ProfileCommand;

import org.junit.jupiter.api.*;

import tools.jackson.databind.json.JsonMapper;

import java.util.*;

class NullUpdateContractTest {
    private final JsonMapper json =
            JsonMapper.builder()
                    .disable(
                            tools.jackson.databind.DeserializationFeature
                                    .FAIL_ON_UNKNOWN_PROPERTIES)
                    .build();

    @Test
    void missingAndNullAreTheSameCommandButEmptyValuesRemainUpdates() throws Exception {
        var node = json.createObjectNode();
        for (var field : ProductEditCommand.class.getRecordComponents())
            node.putNull(field.getName());
        var nullable = json.treeToValue(node, ProductEditCommand.class);
        assertEquals(json.readValue("{}", ProductEditCommand.class), nullable);
        for (var field : nullable.getClass().getRecordComponents())
            assertNull(field.getAccessor().invoke(nullable));
        var explicit =
                json.readValue(
                        "{\"description\":\"\",\"price\":0,\"variants\":[],\"styleTags\":[]}",
                        ProductEditCommand.class);
        assertEquals("", explicit.description());
        assertEquals(0d, explicit.price());
        assertEquals(List.of(), explicit.variants());
        assertEquals(List.of(), explicit.styleTags());
    }

    @Test
    void nullConsentRetainsWhileFalseRevokes() {
        var keep =
                json.readValue(
                        "{\"fitConsent\":null,\"stylePreferences\":null}", ProfileCommand.class);
        assertNull(keep.fitConsent());
        assertNull(keep.stylePreferences());
        assertFalse(json.readValue("{\"fitConsent\":false}", ProfileCommand.class).fitConsent());
    }

    @Test
    void variantNullValuesRetainButFalseIsExplicit() {
        var input =
                json.readValue(
                                "{\"variants\":[{\"id\":\"v\",\"stockQuantity\":null,\"costPrice\":null,\"active\":false}]}",
                                ProductEditCommand.class)
                        .variants()
                        .getFirst();
        assertNull(input.stockQuantity());
        assertNull(input.costPrice());
        assertFalse(input.active());
    }
}
