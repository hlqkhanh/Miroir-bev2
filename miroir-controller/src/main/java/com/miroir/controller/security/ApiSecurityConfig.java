package com.miroir.controller.security;

import com.miroir.application.catalog.ProductSupport;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.JsonPort;
import com.miroir.domain.shared.OriginPolicy;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig {
    @Bean
    public AuthenticationManager apiAuthenticationManager(IdentitySupport identity) {
        return new ProviderManager(new BearerAccountAuthenticationProvider(identity));
    }

    @Bean
    public SecurityFilterChain apiSecurity(
            HttpSecurity http,
            AuthenticationManager manager,
            ProductSupport products,
            JsonPort json,
            Environment environment)
            throws Exception {
        var errors = new ApiSecurityErrors();
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(c -> c.requireExplicitSave(true))
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .cors(
                        c ->
                                c.configurationSource(
                                        request -> {
                                            var configuration = new CorsConfiguration();
                                            String origin = request.getHeader("Origin");
                                            if (origin != null
                                                    && OriginPolicy.allowed(
                                                            origin,
                                                            environment.getProperty(
                                                                    "FRONTEND_URL", "")))
                                                configuration.setAllowedOrigins(List.of(origin));
                                            configuration.setAllowedMethods(
                                                    List.of(
                                                            "GET", "POST", "PUT", "PATCH", "DELETE",
                                                            "OPTIONS"));
                                            configuration.setAllowedHeaders(List.of("*"));
                                            configuration.setExposedHeaders(List.of("X-Instance-Id", "Retry-After"));
                                            return configuration;
                                        }))
                .exceptionHandling(
                        e ->
                                e.authenticationEntryPoint(errors::unauthorized)
                                        .accessDeniedHandler(errors::forbidden))
                .addFilterBefore(
                        new BearerAccountAuthenticationFilter(manager, errors, products),
                        AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(
                        a ->
                                a.dispatcherTypeMatchers(
                                                DispatcherType.ERROR, DispatcherType.FORWARD)
                                        .permitAll()
                                        .requestMatchers(
                                                r ->
                                                        ApiRoutePolicy.requiredRole(r)
                                                                == AccountRole.ADMIN)
                                        .hasRole("ADMIN")
                                        .requestMatchers(
                                                r ->
                                                        ApiRoutePolicy.requiredRole(r)
                                                                == AccountRole.SHOP_OWNER)
                                        .hasRole("SHOP_OWNER")
                                        .requestMatchers(
                                                r ->
                                                        ApiRoutePolicy.requiredRole(r)
                                                                == AccountRole.USER)
                                        .hasRole("USER")
                                        .anyRequest()
                                        .permitAll());
        return http.build();
    }
}
