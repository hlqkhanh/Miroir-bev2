package com.miroir.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miroir.application.shared.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.crypto.bcrypt.BCrypt;

public final class JwtSecurityAdapter implements SecurityPort {
    private final String secret, adminSecret;
    private final long ttl, adminTtl;
    private final ObjectMapper json = new ObjectMapper();

    public JwtSecurityAdapter(String secret, String adminSecret, long ttl, long adminTtl) {
        this.secret = secret;
        this.adminSecret = adminSecret == null ? secret : adminSecret;
        this.ttl = ttl;
        this.adminTtl = adminTtl;
    }

    public String hash(String p) {
        return BCrypt.hashpw(p, BCrypt.gensalt(12));
    }

    public boolean matches(String p, String hash) {
        try {
            return BCrypt.checkpw(p, hash);
        } catch (Exception e) {
            return false;
        }
    }

    private String encode(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private byte[] mac(String input, boolean admin) throws Exception {
        String key = admin ? adminSecret : secret;
        if (key == null || key.isBlank())
            throw new ApiFailure(503, "JWT_SECRET is not configured.");
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return m.doFinal(input.getBytes(StandardCharsets.UTF_8));
    }

    public String sign(Map<String, Object> claims, boolean admin) {
        try {
            var payload = new LinkedHashMap<>(claims);
            long now = System.currentTimeMillis() / 1000;
            payload.put("iat", now);
            payload.put("exp", now + (admin ? adminTtl : ttl));
            String content =
                    encode(json.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT")))
                            + "."
                            + encode(json.writeValueAsBytes(payload));
            return content + "." + encode(mac(content, admin));
        } catch (ApiFailure e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> verify(String token, boolean admin) {
        try {
            String[] p = token.split("\\.");
            if (p.length != 3) throw new Exception();
            Map<String, Object> header =
                    json.readValue(Base64.getUrlDecoder().decode(p[0]), Map.class);
            if (!"HS256".equals(header.get("alg"))
                    || !MessageDigest.isEqual(
                            mac(p[0] + "." + p[1], admin), Base64.getUrlDecoder().decode(p[2])))
                throw new Exception();
            Map<String, Object> claims =
                    json.readValue(Base64.getUrlDecoder().decode(p[1]), Map.class);
            long now = System.currentTimeMillis() / 1000;
            if (claims.containsKey("exp")
                    && (!(claims.get("exp") instanceof Number n) || n.doubleValue() <= now))
                throw new Exception();
            if (claims.containsKey("nbf")
                    && (!(claims.get("nbf") instanceof Number n) || n.doubleValue() > now))
                throw new Exception();
            return claims;
        } catch (ApiFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ApiFailure(401, "Invalid or expired user token.");
        }
    }
}
