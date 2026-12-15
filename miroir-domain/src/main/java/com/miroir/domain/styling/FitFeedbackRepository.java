package com.miroir.domain.styling;

import java.util.Optional;

public interface FitFeedbackRepository {
    Optional<FitFeedback.OrderLine> orderLine(String orderId, String variantId);

    void appendObservation(FitObservation event);

    void appendFeedback(FitFeedback feedback);
}
