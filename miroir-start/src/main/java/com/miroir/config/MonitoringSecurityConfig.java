package com.miroir.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/** Metrics credentials are separate from customer, shop and admin JWTs. */
@Configuration(proxyBeanMethods = false)
public class MonitoringSecurityConfig {

    @Bean
    @Order(0)
    public SecurityFilterChain monitoringSecurity(
        HttpSecurity http,
        Environment environment
    ) throws Exception {
        String token = environment.getProperty("MIROIR_METRICS_TOKEN", "");

        http.securityMatcher("/actuator", "/actuator/**")
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(AbstractHttpConfigurer::disable)
            .csrf(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, failure) -> response.sendError(403))
                .accessDeniedHandler((request, response, failure) -> response.sendError(403))
            )
            .authorizeHttpRequests(access -> access
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/prometheus").access(
                    (authentication, context) -> new AuthorizationDecision(
                        authorized(token, context.getRequest().getHeader("Authorization"))
                    )
                )
                .anyRequest().denyAll()
            );

        return http.build();
    }

    static boolean authorized(String expectedToken, String authorization) {
        if (expectedToken == null || expectedToken.length() < 24 || authorization == null) {
            return false;
        }

        return MessageDigest.isEqual(
            ("Bearer " + expectedToken).getBytes(StandardCharsets.UTF_8),
            authorization.getBytes(StandardCharsets.UTF_8)
        );
    }
}
