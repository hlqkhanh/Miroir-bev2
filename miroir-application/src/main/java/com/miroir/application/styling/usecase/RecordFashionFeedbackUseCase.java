package com.miroir.application.styling.usecase;

import com.miroir.application.styling.FeedbackDocumentsPort;
import com.miroir.domain.styling.*;

import java.util.Map;

public class RecordFashionFeedbackUseCase {

    private final FashionMemoryRepository memories;

    private final FeedbackDocumentsPort documents;

    public RecordFashionFeedbackUseCase(
            FashionMemoryRepository memories, FeedbackDocumentsPort documents) {
        this.memories = memories;
        this.documents = documents;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(
            FashionPreferenceFeedback feedback,
            com.miroir.application.styling.model.FashionFeedbackMetadata metadata) {
        {
            documents.fashionEvent(feedback, metadata);
            memories.apply(feedback);
            return documents.memory(feedback.userId());
        }
    }
}
