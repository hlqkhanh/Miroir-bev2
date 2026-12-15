package com.miroir.controller.security;

import com.miroir.application.identity.command.LoginCommand;
import com.miroir.application.identity.command.PublicLoginCommand;
import com.miroir.application.identity.command.PasswordResetCommand;
import com.miroir.application.shared.AuthRateLimiter;
import com.miroir.controller.identity.IdentityController;
import com.miroir.controller.identity.PasswordResetController;
import com.miroir.controller.shared.RequestRateLimits;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.Locale;

/** Runs after typed JSON binding, before any account lookup, BCrypt or OTP work. */
@RestControllerAdvice(assignableTypes = {IdentityController.class, PasswordResetController.class})
public final class AuthRateLimitAdvice extends RequestBodyAdviceAdapter {
    private final ObjectProvider<AuthRateLimiter> limiter;

    public AuthRateLimitAdvice(ObjectProvider<AuthRateLimiter> limiter) {
        this.limiter = limiter;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type type, Class<? extends HttpMessageConverter<?>> converter) {
        return parameter.getParameterType() == PublicLoginCommand.class
                || parameter.getParameterType() == LoginCommand.class
                || parameter.getParameterType() == PasswordResetCommand.class;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage input, MethodParameter parameter,
            Type type, Class<? extends HttpMessageConverter<?>> converter) {
        AuthRateLimiter shared = limiter.getIfAvailable();
        if (shared == null) return body; // Explicitly disabled standalone/test configuration.
        AuthRateLimiter.Action action;
        String subject;
        if (body instanceof LoginCommand command) {
            action = AuthRateLimiter.Action.LOGIN;
            subject = normalize(command.email()); // Shared across admin/user/shop role probes.
        } else if (body instanceof PublicLoginCommand command) {
            action = AuthRateLimiter.Action.LOGIN;
            subject = normalize(command.email());
        } else {
            var command = (PasswordResetCommand) body;
            action = "request".equals(parameter.getMethod().getName())
                    ? AuthRateLimiter.Action.RESET_REQUEST : AuthRateLimiter.Action.RESET_CODE;
            subject = ("shop_owner".equals(command.accountType()) ? "shop_owner" : "user")
                    + ":" + normalize(command.email());
        }
        var decision = shared.acquire(action, subject);
        if (!decision.allowed()) throw new RequestRateLimits.Rejected(
                "Too many authentication attempts. Please try again later.", decision.retryAfterSeconds());
        return body;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
