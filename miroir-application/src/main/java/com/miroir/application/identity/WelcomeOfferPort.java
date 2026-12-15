package com.miroir.application.identity;

public interface WelcomeOfferPort {
    void claim(String userId, String orderId, java.time.Instant now);

    void restoreForCancelledOrder(String userId, String orderId);
}
