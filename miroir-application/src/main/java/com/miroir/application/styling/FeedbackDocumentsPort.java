package com.miroir.application.styling;

import com.miroir.domain.catalog.model.*;
import com.miroir.domain.styling.*;
import java.util.Map;

public interface FeedbackDocumentsPort {
    void fashionEvent(
            FashionPreferenceFeedback feedback,
            com.miroir.application.styling.model.FashionFeedbackMetadata metadata);

    Map<String, Object> memory(String user);

    Map<String, Object> observationDocument(FitObservation event);

    Map<String, Object> feedbackDocument(FitFeedback feedback);

    Map<String, Object> reviewResult(ProductReview review, ReviewSummary summary);

    void reviewEvent(ProductReview review, Map<String, Object> metadata);
}
