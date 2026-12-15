package com.miroir.application.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.shipping.CreateShippingOrderSupport;
import java.util.Map;

public final class OrderEffects {
    private final BillingSupport billing;
    private final CreateShippingOrderSupport shipping;

    public OrderEffects(BillingSupport b, CreateShippingOrderSupport s) {
        billing = b;
        shipping = s;
    }

    public Map<String, Object> status(Map<String, Object> order, String status) {
        if ("shipping".equals(status) && order.get("shippingProvider") != null)
            try {
                shipping.execute(text(order, "shopId"), order);
            } catch (RuntimeException e) {
                System.getLogger(getClass().getName())
                        .log(
                                System.Logger.Level.ERROR,
                                "Shipping creation failed: " + e.getClass().getSimpleName());
            }
        return commission(order);
    }

    public Map<String, Object> commission(Map<String, Object> order) {
        try {
            billing.commission(text(order, "id"));
        } catch (RuntimeException e) {
            System.getLogger(getClass().getName())
                    .log(
                            System.Logger.Level.ERROR,
                            "Commission sync deferred: " + e.getClass().getSimpleName());
        }
        return order;
    }
}
