package com.miroir.controller.security;

import com.miroir.application.identity.command.LoginCommand;
import com.miroir.application.identity.command.PublicLoginCommand;
import com.miroir.application.identity.command.PasswordResetCommand;
import com.miroir.application.shared.AuthRateLimiter;
import com.miroir.controller.shared.GlobalExceptionHandler;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.annotation.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class AuthRateLimitAdviceTest {
    @RestController
    static class Probe {
        public void login(LoginCommand input) {}
        public void commonLogin(PublicLoginCommand input) {}
        public void request(PasswordResetCommand input) {}
        public void verify(PasswordResetCommand input) {}
        public void confirm(PasswordResetCommand input) {}
        @GetMapping("/unavailable")
        public Object unavailable() { throw new AuthRateLimiter.Unavailable(); }
    }

    private AuthRateLimitAdvice advice(AuthRateLimiter limiter) {
        var beans = new StaticListableBeanFactory(); beans.addBean("limiter", limiter);
        return new AuthRateLimitAdvice(beans.getBeanProvider(AuthRateLimiter.class));
    }

    private void invoke(AuthRateLimitAdvice advice, String method, Object input) throws Exception {
        var parameter = new MethodParameter(Probe.class.getMethod(method, input.getClass()), 0);
        advice.afterBodyRead(input, null, parameter, input.getClass(), null);
    }

    @Test
    void normalizesSubjectsAndSharesVerifyWithConfirmButPreservesAccountType() throws Exception {
        var calls = new java.util.ArrayList<String>();
        var advice = advice((action, subject) -> { calls.add(action + ":" + subject); return new AuthRateLimiter.Decision(true, 0); });
        invoke(advice, "login", new LoginCommand(" Person@Example.com ", "secret"));
        invoke(advice, "commonLogin", new PublicLoginCommand(" Person@Example.com ", "secret", "CUSTOMER"));
        invoke(advice, "request", new PasswordResetCommand(" Person@Example.com ", "other", null, null));
        invoke(advice, "verify", new PasswordResetCommand("person@example.com", "shop_owner", "123456", null));
        invoke(advice, "confirm", new PasswordResetCommand("person@example.com", "shop_owner", "123456", "new"));
        assertEquals(java.util.List.of("LOGIN:person@example.com", "LOGIN:person@example.com", "RESET_REQUEST:user:person@example.com",
                "RESET_CODE:shop_owner:person@example.com", "RESET_CODE:shop_owner:person@example.com"), calls);
    }

    @Test
    void rejectsBeforeControllerWorkAndPropagatesRetrySeconds() {
        var advice = advice((action, subject) -> new AuthRateLimiter.Decision(false, 9));
        var error = assertThrows(com.miroir.controller.shared.RequestRateLimits.Rejected.class,
                () -> invoke(advice, "login", new LoginCommand("a", "b")));
        assertEquals(9, error.retry());
    }

    @Test
    void redisOutageHasTyped503EnvelopeAndRetryHeader() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Probe())
                .setControllerAdvice(new GlobalExceptionHandler(new ResponseMapper())).build();
        var response = mvc.perform(get("/unavailable")).andReturn().getResponse();
        assertEquals(503, response.getStatus()); assertEquals("1", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("Authentication is temporarily unavailable"));
    }
}
