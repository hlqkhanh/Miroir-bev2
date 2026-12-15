package com.miroir.controller.shared;

import com.miroir.application.shared.ApiFailure;

import jakarta.servlet.http.*;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.*;

import java.util.*;

@Configuration
public class MultipartValidationConfig implements WebMvcConfigurer {
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(
                new HandlerInterceptor() {
                    public boolean preHandle(
                            HttpServletRequest request,
                            HttpServletResponse response,
                            Object handler) {
                        if (!(request instanceof MultipartHttpServletRequest multipart))
                            return true;
                        String pattern =
                                String.valueOf(
                                        request.getAttribute(
                                                HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
                        String path = request.getRequestURI();
                        Map<String, Integer> fields;
                        boolean
                                excel =
                                        path.endsWith("/import")
                                                && (path.startsWith("/api/shop-products/")
                                                        || path.startsWith("/api/admin/shops/")),
                                chat =
                                        path.matches(
                                                "/api/(shop-chat|chat)/conversations/[^/]+/messages");
                        if (excel) fields = Map.of("file", 1);
                        else if (path.equals("/api/tryon")
                                || path.equals("/api/tryon/")
                                || path.equals("/api/tryon/custom"))
                            fields =
                                    Map.of(
                                            "modelImage",
                                            1,
                                            "dressImage",
                                            1,
                                            "upperImage",
                                            1,
                                            "lowerImage",
                                            1);
                        else if (path.equals("/api/tryon/catalog"))
                            fields = Map.of("modelImage", 1, "image", 1);
                        else if (chat || path.contains("/returns/") || path.contains("/disputes"))
                            fields = Map.of("images", 3);
                        else fields = Map.of("image", 1);
                        if (!(handler instanceof org.springframework.web.method.HandlerMethod))
                            return true;
                        for (var entry : multipart.getMultiFileMap().entrySet()) {
                            if (!fields.containsKey(entry.getKey())
                                    || entry.getValue().size() > fields.get(entry.getKey()))
                                throw new ApiFailure(400, "Upload file limits were exceeded.");
                            for (var file : entry.getValue()) {
                                if (file.getSize() > (excel ? 20L : 10L) * 1024 * 1024)
                                    throw new ApiFailure(400, "Uploaded file is too large.");
                                String type =
                                        file.getContentType() == null ? "" : file.getContentType();
                                if (excel) {
                                    String name =
                                            file.getOriginalFilename() == null
                                                    ? ""
                                                    : file.getOriginalFilename()
                                                            .toLowerCase(Locale.ROOT);
                                    if (!type.equals(
                                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                                            && !name.endsWith(".xlsx"))
                                        throw new ApiFailure(400, "Only .xlsx files are allowed.");
                                } else if (chat) {
                                    if (!Set.of(
                                                    "image/jpeg",
                                                    "image/png",
                                                    "image/webp",
                                                    "image/heic",
                                                    "image/heif")
                                            .contains(type.toLowerCase(Locale.ROOT)))
                                        throw new ApiFailure(
                                                400,
                                                "Only image files in JPEG, PNG, WebP, HEIC, or HEIF"
                                                        + " format are allowed.");
                                } else if (!type.startsWith("image/"))
                                    throw new ApiFailure(400, "Only image files are allowed.");
                            }
                        }
                        return true;
                    }
                });
    }
}
