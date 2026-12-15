package com.miroir.application.styling.usecase;

import com.miroir.application.shared.*;
import com.miroir.application.styling.FeedbackDocumentsPort;
import com.miroir.domain.styling.*;

import java.time.Instant;
import java.util.*;

public class RecordFitFeedbackUseCase {

    private final FitFeedbackRepository feedback;

    private final FeedbackDocumentsPort documents;

    public RecordFitFeedbackUseCase(
            FitFeedbackRepository feedback, FeedbackDocumentsPort documents) {
        this.feedback = feedback;
        this.documents = documents;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> event(FitObservation event) {
        return DomainFailures.translate(
                () -> {
                    FitObservation.validateType(event.type());
                    feedback.appendObservation(event);
                    return documents.observationDocument(event);
                });
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            String user, String actor, String order, String variant, String outcome) {
        return DomainFailures.translate(
                () -> {
                    FitFeedback.validateOutcome(outcome);
                    {
                        var line =
                                feedback.orderLine(order, variant)
                                        .orElseThrow(
                                                () ->
                                                        new ApiFailure(
                                                                404,
                                                                "Delivered order was not found."));
                        line.authorize(user);
                        var result =
                                new FitFeedback(
                                        UUID.randomUUID().toString(),
                                        actor,
                                        order,
                                        line.productId(),
                                        line.shopId(),
                                        line.variantId(),
                                        outcome,
                                        Instant.now());
                        feedback.appendFeedback(result);
                        return documents.feedbackDocument(result);
                    }
                });
    }
}
