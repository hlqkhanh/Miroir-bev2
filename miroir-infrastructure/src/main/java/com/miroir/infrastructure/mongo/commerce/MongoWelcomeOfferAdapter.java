package com.miroir.infrastructure.mongo.commerce;

import static com.miroir.domain.shared.Values.*;
import com.miroir.application.identity.WelcomeOfferPort;
import com.miroir.application.shared.Store;

public final class MongoWelcomeOfferAdapter implements WelcomeOfferPort {
    private final Store store;

    public MongoWelcomeOfferAdapter(Store store) {
        this.store = store;
    }

    public void claim(String user, String order, java.time.Instant now) {
        com.miroir.domain.shared.DomainViolation.require(
                store.update(
                                "users",
                                m("id", user, "welcomeOffer.status", "available"),
                                m(
                                        "$set",
                                        m(
                                                "welcomeOffer.status",
                                                "redeemed",
                                                "welcomeOffer.redeemedOrderId",
                                                order,
                                                "welcomeOffer.redeemedAt",
                                                java.util.Date.from(now))),
                                false,
                                false)
                        > 0,
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Ưu đãi chào mừng đã được sử dụng. Vui lòng tải lại giỏ hàng.");
    }

    public void restoreForCancelledOrder(String user, String order) {
        store.update(
                "users",
                m(
                        "id",
                        user,
                        "welcomeOffer.status",
                        "redeemed",
                        "welcomeOffer.redeemedOrderId",
                        order),
                m(
                        "$set",
                        m("welcomeOffer.status", "available", "welcomeOffer.redeemedOrderId", null),
                        "$unset",
                        m("welcomeOffer.redeemedAt", "")),
                false,
                false);
    }
}
