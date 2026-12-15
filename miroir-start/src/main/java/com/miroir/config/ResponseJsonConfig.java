package com.miroir.config;

import com.miroir.controller.shared.response.ResponseFieldFilter;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ResponseJsonConfig {
    @Bean
    JsonMapperBuilderCustomizer responseFields() {
        return builder -> builder.filterProvider(ResponseFieldFilter.provider());
    }
}
