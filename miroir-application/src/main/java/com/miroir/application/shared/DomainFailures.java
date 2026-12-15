package com.miroir.application.shared;

import com.miroir.domain.shared.DomainViolation;
import java.util.function.Supplier;

/** Compatibility boundary: retain legacy application/API error contracts. */
public final class DomainFailures {
    private DomainFailures() {}

    public static <T> T translate(Supplier<T> command) {
        try {
            return command.get();
        } catch (DomainViolation e) {
            throw new ApiFailure(
                    switch (e.kind()) {
                        case INVALID_INPUT -> 400;
                        case NOT_FOUND -> 404;
                        case CONFLICT -> 409;
                        case FORBIDDEN -> 403;
                    },
                    e.getMessage());
        }
    }
}
