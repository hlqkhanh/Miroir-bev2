package com.miroir.controller.shared.response;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.miroir.application.shared.ApiFailure;
import com.miroir.application.catalog.CatalogCacheUnavailable;
import com.miroir.application.styling.TryOnFailure;
import com.miroir.application.styling.usecase.RecommendOutfitUseCase;
import com.miroir.controller.shared.*;
import com.miroir.domain.shared.DomainViolation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import tools.jackson.databind.json.JsonMapper;

import java.util.*;

class ExceptionResponseContractTest {
    private static final JsonMapper JSON =
            JsonMapper.builder().filterProvider(ResponseFieldFilter.provider()).build();
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc =
                MockMvcBuilders.standaloneSetup(new Probe())
                        .setControllerAdvice(new GlobalExceptionHandler(new ResponseMapper()))
                        .setMessageConverters(new JacksonJsonHttpMessageConverter(JSON))
                        .build();
    }

    @RestController
    static class Probe {
        @GetMapping("/failure/{kind}")
        public MessageResponse failure(@PathVariable String kind) {
            switch (kind) {
                case "catalog" -> throw new CatalogCacheUnavailable();
                case "api" ->
                        throw new ApiFailure(
                                409,
                                "Existing failure",
                                Map.of("subscriptionRequired", true, "planCode", "STARTER_A"));
                case "domain" ->
                        throw new DomainViolation(
                                DomainViolation.Kind.NOT_FOUND, "Product was not found.");
                case "rate" -> throw new RequestRateLimits.Rejected("Try later", 17);
                case "growth" -> throw new SubscriptionRequiredException(true);
                case "starter" -> throw new SubscriptionRequiredException(false);
                case "grounding" -> throw new RecommendOutfitUseCase.GroundingFailure(List.of("p"));
                case "changed" ->
                        throw new TryOnFailure(409, "TRYON_ACCOUNT_CHANGED", "Account changed");
                default -> throw new IllegalStateException("private diagnostic");
            }
        }

        @PostMapping("/body")
        public ResultMessage<Void> body(@RequestBody Map<String, String> input) {
            return ResultUtil.success("OK");
        }
    }

    private void check(String kind, int status, String expected) throws Exception {
        var response = mvc.perform(get("/failure/" + kind)).andReturn().getResponse();
        assertEquals(status, response.getStatus());
        assertEquals(
                expectedEnvelope(status, expected), JSON.readTree(response.getContentAsString()));
    }

    private tools.jackson.databind.JsonNode expectedEnvelope(int status, String legacy) {
        var old = JSON.readTree(legacy);
        var result = JSON.createObjectNode();
        result.put("success", false);
        result.put("code", status);
        result.put(
                "message",
                old.has("message")
                        ? old.path("message").asString()
                        : old.path("errorMessage").asString());
        var details = ((tools.jackson.databind.node.ObjectNode) old).deepCopy();
        details.remove("success");
        details.remove("message");
        if (details.isEmpty()) result.putNull("result");
        else result.set("result", details);
        return result;
    }

    @Test
    void apiDetailsRetainTheirExistingFlatShape() throws Exception {
        check(
                "api",
                409,
                "{\"success\":false,\"message\":\"Existing"
                        + " failure\",\"subscriptionRequired\":true,\"planCode\":\"STARTER_A\"}");
    }

    @Test
    void domainFailureUsesTheExistingNotFoundContract() throws Exception {
        check("domain", 404, "{\"success\":false,\"message\":\"Product was not found.\"}");
    }

    @Test
    void rateLimitKeepsRetryAfterHeader() throws Exception {
        check("rate", 429, "{\"success\":false,\"message\":\"Try later\"}");
        assertEquals(
                "17",
                mvc.perform(get("/failure/rate"))
                        .andReturn()
                        .getResponse()
                        .getHeader("Retry-After"));
    }

    @Test
    void growthFailureDoesNotAddStarterPlanCode() throws Exception {
        check(
                "growth",
                403,
                "{\"success\":false,\"message\":\"Growth or Pro Insight plan is"
                        + " required.\",\"subscriptionRequired\":true}");
    }

    @Test
    void inactiveSubscriptionRetainsStarterPlanCode() throws Exception {
        check(
                "starter",
                403,
                "{\"success\":false,\"message\":\"Active shop owner subscription is"
                        + " required.\",\"subscriptionRequired\":true,\"planCode\":\"STARTER_A\"}");
    }

    @Test
    void groundingFailureIsHandledOutsideTheController() throws Exception {
        check(
                "grounding",
                502,
                "{\"success\":false,\"message\":\"Gemini returned product IDs outside the retrieved"
                        + " context after retry.\",\"invalidProductIds\":[\"p\"]}");
    }

    @Test
    void accountChangedKeepsItsDistinctTryOnErrorShape() throws Exception {
        check(
                "changed",
                409,
                "{\"success\":false,\"status\":\"failed\",\"errorMessage\":\"Account"
                        + " changed\",\"code\":\"TRYON_ACCOUNT_CHANGED\"}");
    }

    @Test
    void catalogTimeoutReturns503WithRetryAfterAndStandardEnvelope() throws Exception {
        var response = mvc.perform(get("/failure/catalog")).andReturn().getResponse();
        assertEquals(503, response.getStatus());
        assertEquals("1", response.getHeader("Retry-After"));
        var body = JSON.readTree(response.getContentAsString());
        assertFalse(body.path("success").asBoolean());
        assertEquals(503, body.path("code").asInt());
        assertEquals("Catalog is temporarily busy. Please try again shortly.", body.path("message").asText());
        assertTrue(body.path("result").isNull());
    }

    @Test
    void unexpectedErrorDoesNotExposeInternalMessage() throws Exception {
        check("unexpected", 500, "{\"success\":false,\"message\":\"Internal server error\"}");
    }

    @Test
    void malformedJsonKeepsTheExistingBindingFailure() throws Exception {
        var response =
                mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content("{"))
                        .andReturn()
                        .getResponse();
        assertEquals(400, response.getStatus());
        assertEquals(
                expectedEnvelope(400, "{\"success\":false,\"message\":\"Invalid JSON request.\"}"),
                JSON.readTree(response.getContentAsString()));
    }
}
