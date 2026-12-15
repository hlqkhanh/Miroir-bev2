package com.miroir.controller.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.miroir.application.catalog.ProductSupport;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.JsonPort;

import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import tools.jackson.databind.json.JsonMapper;

import java.util.*;

class SecurityMvcTest {

    AnnotationConfigWebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class, ApiSecurityConfig.class, ProbeController.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void close() {
        context.close();
        SecurityContextHolder.clearContext();
    }

    @Configuration
    @EnableWebMvc
    static class Config {

        @Bean
        SecurityFixture fixture() {
            return new SecurityFixture();
        }

        @Bean
        IdentitySupport identity(SecurityFixture fixture) {
            return fixture.identity();
        }

        @Bean
        ProductSupport products() {
            return new ProductSupport(null, null, null, null, null, null);
        }

        @Bean
        JsonPort json() {
            return new JsonPort() {

                final JsonMapper mapper = JsonMapper.builder().build();

                public String encode(Object value) {
                    return mapper.writeValueAsString(value);
                }

                @SuppressWarnings("unchecked")
                public Map<String, Object> decode(String value) {
                    return mapper.readValue(value, Map.class);
                }
            };
        }
    }

    @RestController
    public static class ProbeController {

        @GetMapping("/api/users/security-probe")
        @PreAuthorize("hasRole('USER')")
        public Map<String, Object> user(@AuthenticationPrincipal AuthenticatedAccount principal) {
            return Map.of("id", principal.id());
        }

        @PostMapping("/api/users/security-probe")
        @PreAuthorize("hasRole('USER')")
        public Map<String, Object> post(@AuthenticationPrincipal AuthenticatedAccount principal) {
            return Map.of("id", principal.id());
        }

        @GetMapping("/api/admin/security-probe")
        @PreAuthorize("hasRole('ADMIN')")
        public Map<String, Object> admin(@AuthenticationPrincipal AuthenticatedAccount principal) {
            return Map.of("id", principal.id());
        }

        @GetMapping("/api/security-method-probe")
        @PreAuthorize("hasRole('ADMIN')")
        public Map<String, Object> guarded() {
            return Map.of("allowed", true);
        }

        @GetMapping("/api/payments/plans")
        public Map<String, Object> plans() {
            return Map.of("public", true);
        }

        @PostMapping("/api/stylist/recommend")
        public Map<String, Object> optional(
                @AuthenticationPrincipal AuthenticatedAccount principal) {
            return Map.of("id", principal == null ? "" : principal.id());
        }
    }

    @Test
    void principalIsResolvedWithoutSessionsAndContextDoesNotLeak() throws Exception {
        var result =
                mvc.perform(get("/api/users/security-probe").header("Authorization", "Bearer user"))
                        .andReturn();
        assertEquals(200, result.getResponse().getStatus());
        assertEquals("{\"id\":\"user-id\"}", result.getResponse().getContentAsString());
        assertNull(result.getRequest().getSession(false));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(
                401,
                mvc.perform(get("/api/users/security-probe"))
                        .andReturn()
                        .getResponse()
                        .getStatus());
    }

    @Test
    void roleMismatchAndAdminKeyStayRejected() throws Exception {
        assertEquals(
                401,
                mvc.perform(get("/api/admin/security-probe").header("Authorization", "Bearer user"))
                        .andReturn()
                        .getResponse()
                        .getStatus());
        assertEquals(
                200,
                mvc.perform(
                                get("/api/admin/security-probe")
                                        .header("Authorization", "Bearer admin"))
                        .andReturn()
                        .getResponse()
                        .getStatus());
    }

    @Test
    void methodAnnotationEnforcesRolesIndependentlyOfUrlRules() throws Exception {
        var user =
                UsernamePasswordAuthenticationToken.authenticated(
                        new AuthenticatedAccount("user-id", AccountRole.USER, null),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertEquals(
                403,
                mvc.perform(get("/api/security-method-probe").with(authentication(user)))
                        .andReturn()
                        .getResponse()
                        .getStatus());
    }

    @Test
    void publicAndOptionalEndpointsKeepTheirAuthenticationBehavior() throws Exception {
        assertEquals(
                200,
                mvc.perform(get("/api/payments/plans").header("Authorization", "Bearer bad"))
                        .andReturn()
                        .getResponse()
                        .getStatus());
        var optional =
                mvc.perform(
                                post("/api/stylist/recommend")
                                        .header("Authorization", "Bearer expired"))
                        .andReturn();
        assertEquals(200, optional.getResponse().getStatus());
        assertEquals("{\"id\":\"\"}", optional.getResponse().getContentAsString());
        assertEquals(
                "{\"id\":\"user-id\"}",
                mvc.perform(post("/api/stylist/recommend").header("Authorization", "Bearer user"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void csrfTokenIsNotRequiredForBearerOnlyApi() throws Exception {
        assertEquals(
                200,
                mvc.perform(
                                post("/api/users/security-probe")
                                        .header("Authorization", "Bearer user"))
                        .andReturn()
                        .getResponse()
                        .getStatus());
    }

    @Test
    void corsPreflightAndAuthenticationErrorsKeepCorsHeaders() throws Exception {
        var preflight =
                mvc.perform(
                                options("/api/users/security-probe")
                                        .header("Origin", "http://127.0.0.1:5175")
                                        .header("Access-Control-Request-Method", "POST")
                                        .header(
                                                "Access-Control-Request-Headers",
                                                "Authorization,Content-Type"))
                        .andReturn();
        assertEquals(200, preflight.getResponse().getStatus());
        var error =
                mvc.perform(
                                get("/api/users/security-probe")
                                        .header("Origin", "http://127.0.0.1:5175"))
                        .andReturn();
        assertEquals(401, error.getResponse().getStatus());
        assertEquals(
                "http://127.0.0.1:5175",
                error.getResponse().getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    void invalidUploadIsRejectedBeforeMultipartParsing() throws Exception {
        var result =
                mvc.perform(
                                post("/api/shop-products/import")
                                        .contentType("multipart/form-data; boundary=broken")
                                        .content("not a multipart body"))
                        .andReturn();
        assertEquals(401, result.getResponse().getStatus());
        assertTrue(result.getResponse().getContentAsString().contains("Bearer token is required."));
    }
}
