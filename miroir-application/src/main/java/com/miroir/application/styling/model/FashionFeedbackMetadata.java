package com.miroir.application.styling.model;

import com.miroir.domain.shared.Change;

public record FashionFeedbackMetadata(Change<String> outfitId, Change<String> reason) {}
