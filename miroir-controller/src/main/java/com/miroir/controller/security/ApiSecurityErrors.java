package com.miroir.controller.security;

import com.miroir.application.shared.*;
import com.miroir.controller.shared.response.ErrorResponse;
import com.miroir.controller.shared.response.ResponseFieldFilter;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultUtil;

import jakarta.servlet.http.*;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;

import java.io.IOException;

public final class ApiSecurityErrors {
    private static final tools.jackson.databind.json.JsonMapper JSON =
            tools.jackson.databind.json.JsonMapper.builder()
                    .filterProvider(ResponseFieldFilter.provider())
                    .build();

    public void write(HttpServletRequest request, HttpServletResponse response, ApiFailure failure)
            throws IOException {
        response.setStatus(failure.status());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        var details =
                failure.details().isEmpty()
                        ? null
                        : new ResponseMapper().read(failure.details(), ErrorResponse.class);
        var body = ResultUtil.error(failure.status(), failure.getMessage(), details);
        JSON.writeValue(response.getWriter(), body);
    }

    public void unauthorized(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception)
            throws IOException {
        var role = ApiRoutePolicy.requiredRole(request);
        String message =
                role == AccountRole.ADMIN
                        ? "Admin bearer token is required."
                        : role == AccountRole.SHOP_OWNER
                                ? "Bearer token is required."
                                : "User bearer token is required.";
        write(request, response, new ApiFailure(401, message));
    }

    public void forbidden(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception)
            throws IOException {
        write(request, response, new ApiFailure(403, "Access is denied."));
    }
}
