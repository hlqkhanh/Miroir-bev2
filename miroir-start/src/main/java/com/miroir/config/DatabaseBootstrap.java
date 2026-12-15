package com.miroir.config;

import com.miroir.application.shared.JsonPort;
import com.miroir.infrastructure.mongo.MongoStore;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration
public class DatabaseBootstrap {
    @Bean
    @ConditionalOnProperty(
            name = "MONGO_INITIALIZE_INDEXES",
            havingValue = "true",
            matchIfMissing = true)
    ApplicationRunner initializeIndexes(MongoStore store, JsonPort json) {
        return arguments -> store.ensureIndexes(json);
    }
}
