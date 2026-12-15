package com.miroir.infrastructure.security;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miroir.application.shared.ApiFailure;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JwtInteropTest {
    @SuppressWarnings("unchecked")
    private Map<String, Object> fixture() throws Exception {
        return new ObjectMapper()
                .readValue(getClass().getResourceAsStream("/jwt-interop.json"), Map.class);
    }

    @Test
    void acceptsExistingNodeJwtAndBcryptHash() throws Exception {
        var f = fixture();
        var adapter = new JwtSecurityAdapter((String) f.get("secret"), null, 3600, 3600);
        assertEquals("fixture-user", adapter.verify((String) f.get("valid"), false).get("userId"));
        assertTrue(adapter.matches((String) f.get("password"), (String) f.get("hash")));
        assertFalse(adapter.matches("wrong", (String) f.get("hash")));
    }

    @Test
    void rejectsExpiredAndTamperedJwt() throws Exception {
        var f = fixture();
        var adapter = new JwtSecurityAdapter((String) f.get("secret"), null, 3600, 3600);
        assertThrows(ApiFailure.class, () -> adapter.verify((String) f.get("expired"), false));
        assertThrows(ApiFailure.class, () -> adapter.verify((String) f.get("valid") + "x", false));
    }

    @Test
    void generatedJwtUsesCompatibleHeaderAndClaims() throws Exception {
        var f = fixture();
        var adapter = new JwtSecurityAdapter((String) f.get("secret"), null, 3600, 3600);
        var token = adapter.sign(Map.of("userId", "u", "role", "user"), false);
        assertEquals("u", adapter.verify(token, false).get("userId"));
        var header =
                new ObjectMapper()
                        .readValue(
                                java.util.Base64.getUrlDecoder().decode(token.split("\\.")[0]),
                                Map.class);
        assertEquals("HS256", header.get("alg"));
    }
}
