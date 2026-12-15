package com.miroir.controller.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Modifier;
import java.nio.file.*;
import java.util.*;

class ControllerSecurityContractTest {
    @Test
    void everyProtectedMappingHasMatchingMethodSecurityAndProxyableController() throws Exception {
        Path root = Path.of("src/main/java");
        int secured = 0, optional = 0;
        try (var paths = Files.walk(root)) {
            for (var path : paths.filter(p -> p.toString().endsWith("Controller.java")).toList()) {
                String source = Files.readString(path);
                assertFalse(source.contains(".authenticate("), path.toString());
                assertFalse(
                        source.contains("@RequestHeader(value = \"Authorization\""),
                        path.toString());
                String name =
                        root.relativize(path)
                                .toString()
                                .replace('\\', '.')
                                .replace('/', '.')
                                .replace(".java", "");
                Class<?> controller = Class.forName(name);
                if (!controller.isAnnotationPresent(RestController.class)) continue;
                var base =
                        AnnotatedElementUtils.findMergedAnnotation(
                                controller, RequestMapping.class);
                var prefixes =
                        base == null || base.value().length == 0 ? new String[] {""} : base.value();
                for (var method : controller.getDeclaredMethods()) {
                    var mapping =
                            AnnotatedElementUtils.findMergedAnnotation(
                                    method, RequestMapping.class);
                    if (mapping == null) continue;
                    var pathsForMethod =
                            mapping.value().length == 0 ? new String[] {""} : mapping.value();
                    var verbs =
                            mapping.method().length == 0
                                    ? new RequestMethod[] {RequestMethod.GET}
                                    : mapping.method();
                    for (String prefix : prefixes)
                        for (String suffix : pathsForMethod)
                            for (var verb : verbs) {
                                String url =
                                        (prefix + suffix)
                                                .replaceAll("\\{[^}]+}", "security-test-id");
                                var request = new MockHttpServletRequest(verb.name(), url);
                                var role = ApiRoutePolicy.requiredRole(request);
                                var annotation = method.getAnnotation(PreAuthorize.class);
                                if (role != null) {
                                    secured++;
                                    assertNotNull(annotation, name + "." + method.getName());
                                    assertEquals(
                                            "hasRole('" + role.name() + "')",
                                            annotation.value(),
                                            url);
                                    assertFalse(Modifier.isFinal(controller.getModifiers()), name);
                                } else {
                                    assertNull(annotation, "A public API became protected: " + url);
                                    if (ApiRoutePolicy.optionalUser(request)) optional++;
                                }
                            }
                }
            }
        }
        assertTrue(secured >= 136);
        assertEquals(1, optional);
    }
}
