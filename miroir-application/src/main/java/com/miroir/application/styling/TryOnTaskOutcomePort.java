package com.miroir.application.styling;

import com.miroir.domain.billing.model.TryOnTaskOutcome;

/** Raw provider errors are opaque integration metadata, never domain state. */
public interface TryOnTaskOutcomePort {
    void record(TryOnTaskOutcome outcome, Object providerError);
}
