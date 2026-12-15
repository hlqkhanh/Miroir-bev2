package com.miroir;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MiroirApplication {

    public static void main(String[] args) {
        if (java.util.Arrays.asList(args).contains("--seed-admin")) {
            try (var store =
                    new com.miroir.infrastructure.mongo.MongoStore(
                            System.getenv("MONGODB_URI"), System.getenv("MONGODB_DB_NAME"))) {
                var security =
                        new com.miroir.infrastructure.security.JwtSecurityAdapter(
                                System.getenv("JWT_SECRET"), null, 604800, 604800);
                try (var context =
                        new org.springframework.context.annotation
                                .AnnotationConfigApplicationContext()) {
                    context.register(SeedTransactionConfiguration.class);
                    context.registerBean(
                            "mongoTransactionManager",
                            org.springframework.data.mongodb.MongoTransactionManager.class,
                            store::transactionManager);
                    context.registerBean(
                            com.miroir.application.identity.usecase.SeedAdminUserUseCase.class,
                            () ->
                                    new com.miroir.application.identity.usecase
                                            .SeedAdminUserUseCase(
                                            new com.miroir.infrastructure.mongo.identity
                                                    .MongoAccountRepository(store.template()),
                                            security));
                    context.refresh();
                    context.getBean(
                                    com.miroir.application.identity.usecase.SeedAdminUserUseCase
                                            .class)
                            .execute(
                                    System.getenv("ADMIN_EMAIL"),
                                    System.getenv("ADMIN_PASSWORD"),
                                    System.getenv("ADMIN_NAME"));
                }
                store.ensureAdminIndex();
                System.out.println("Admin account seeded.");
            }
            return;
        }
        SpringApplication.run(MiroirApplication.class, args);
    }

    @org.springframework.transaction.annotation.EnableTransactionManagement
    public static class SeedTransactionConfiguration {}
}
