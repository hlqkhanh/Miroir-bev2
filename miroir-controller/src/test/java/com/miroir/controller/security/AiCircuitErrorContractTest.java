package com.miroir.controller.security;

import com.miroir.application.styling.AiFailure;
import com.miroir.application.styling.TryOnFailure;
import com.miroir.controller.shared.GlobalExceptionHandler;
import com.miroir.controller.shared.response.ResponseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class AiCircuitErrorContractTest {
    @RestController
    static class Probe {
        @GetMapping("/gemini")
        public Object gemini() {
            throw new AiFailure(503, "GEMINI_CIRCUIT_OPEN", "AI temporarily unavailable.", true);
        }

        @GetMapping("/piapi")
        public Object piapi() {
            throw new TryOnFailure(503, "PIAPI_CIRCUIT_OPEN", "Try-on temporarily unavailable.");
        }
    }

    @Test
    void openCircuitErrorsUseTheExistingTyped503Envelope() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Probe())
                .setControllerAdvice(new GlobalExceptionHandler(new ResponseMapper())).build();
        for (String route : new String[] {"/gemini", "/piapi"}) {
            var response = mvc.perform(get(route)).andReturn().getResponse();
            assertEquals(503, response.getStatus());
            var body = JsonMapper.builder().build().readTree(response.getContentAsString());
            assertFalse(body.get("success").asBoolean());
            assertEquals(503, body.get("code").asInt());
            assertTrue(body.get("message").asText().contains("temporarily unavailable"));
            assertTrue(body.has("result"));
            assertFalse(response.getContentAsString().contains("CallNotPermittedException"));
        }
    }
}
