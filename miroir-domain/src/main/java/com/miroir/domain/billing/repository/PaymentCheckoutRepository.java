package com.miroir.domain.billing.repository;

import com.miroir.domain.billing.model.PaymentCheckout;
import java.util.Optional;

public interface PaymentCheckoutRepository {
    Optional<PaymentCheckout> find(String id);

    void save(PaymentCheckout checkout);
}
