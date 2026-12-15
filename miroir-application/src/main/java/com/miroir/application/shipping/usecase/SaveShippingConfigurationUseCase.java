package com.miroir.application.shipping.usecase;

import com.miroir.application.shared.*;
import com.miroir.application.shipping.ShippingConfigurationDetailsPort;
import com.miroir.domain.shipping.ShippingConfigurationRepository;

import java.time.Instant;

public class SaveShippingConfigurationUseCase {

    private final ShippingConfigurationRepository configurations;

    private final ShippingConfigurationDetailsPort details;

    public SaveShippingConfigurationUseCase(
            ShippingConfigurationRepository configurations,
            ShippingConfigurationDetailsPort details) {
        this.configurations = configurations;
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(
            String shop,
            String provider,
            boolean active,
            boolean pickupProvided,
            boolean credentialsProvided,
            String client,
            String token,
            com.miroir.application.shipping.model.ShippingMetadata metadata) {
        DomainFailures.translate(
                () -> {
                    var root = configurations.find(shop, provider);
                    root.configure(
                            active,
                            pickupProvided,
                            credentialsProvided,
                            client,
                            token,
                            Instant.now());
                    configurations.save(root);
                    details.applyMetadata(shop, provider, metadata);
                    return null;
                });
    }
}
