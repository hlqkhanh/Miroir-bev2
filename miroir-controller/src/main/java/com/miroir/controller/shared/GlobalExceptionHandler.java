package com.miroir.controller.shared;

import com.miroir.application.catalog.CatalogCacheUnavailable;
import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.application.styling.usecase.RecommendOutfitUseCase;
import com.miroir.controller.shared.response.*;
import com.miroir.domain.shared.DomainViolation;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Set;

@RestControllerAdvice
public final class GlobalExceptionHandler {
    private final ResponseMapper responses;

    public GlobalExceptionHandler(ResponseMapper responses) {
        this.responses = responses;
    }

    private ResponseEntity<ResultMessage<ErrorResponse>> error(int status, String message) {
        return ResponseEntity.status(status).body(ResultUtil.error(status, message));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> forbidden(Exception error) {
        return error(403, "Access is denied.");
    }

    @ExceptionHandler(tools.jackson.core.JacksonException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> binding(Exception error) {
        return error(400, "Invalid request data.");
    }

    @ExceptionHandler(DomainViolation.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> business(DomainViolation error) {
        int status =
                switch (error.kind()) {
                    case INVALID_INPUT -> 400;
                    case NOT_FOUND -> 404;
                    case CONFLICT -> 409;
                    case FORBIDDEN -> 403;
                };
        return error(status, error.getMessage());
    }

    @ExceptionHandler(ApiFailure.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> domain(ApiFailure error) {
        var details =
                error.details().isEmpty()
                        ? null
                        : responses.read(error.details(), ErrorResponse.class);
        return ResponseEntity.status(error.status())
                .body(ResultUtil.error(error.status(), error.getMessage(), details));
    }

    @ExceptionHandler(CatalogCacheUnavailable.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> catalogUnavailable(
            CatalogCacheUnavailable error) {
        return ResponseEntity.status(503)
                .header("Retry-After", "1")
                .body(ResultUtil.error(503, error.getMessage()));
    }

    @ExceptionHandler(AuthRateLimiter.Unavailable.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> authUnavailable(AuthRateLimiter.Unavailable error) {
        return ResponseEntity.status(503)
                .header("Retry-After", "1")
                .body(ResultUtil.error(503, error.getMessage()));
    }

    @ExceptionHandler(SubscriptionRequiredException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> subscription(
            SubscriptionRequiredException error) {
        var details = new ErrorResponse();
        details.subscriptionRequired = true;
        details.fieldsPresent(Set.of("subscriptionRequired"));
        if (!error.growth()) {
            details.planCode = "STARTER_A";
            details.includeFields("planCode");
        }
        return ResponseEntity.status(403).body(ResultUtil.error(403, error.getMessage(), details));
    }

    @ExceptionHandler(RequestRateLimits.Rejected.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> rate(RequestRateLimits.Rejected error) {
        return ResponseEntity.status(429)
                .header("Retry-After", String.valueOf(error.retry()))
                .body(ResultUtil.error(429, error.getMessage()));
    }

    @ExceptionHandler(AiFailure.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> ai(AiFailure error) {
        return error(error.status(), error.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> size(Exception error) {
        return error(400, "Uploaded file is too large.");
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> input(Exception error) {
        return error(400, "Invalid JSON request.");
    }

    @ExceptionHandler(TryOnFailure.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> tryOn(TryOnFailure error) {
        if (!"TRYON_ACCOUNT_CHANGED".equals(error.code()))
            return error(error.status(), error.getMessage());
        var details = new ErrorResponse();
        details.status = "failed";
        details.errorMessage = error.getMessage();
        details.code = error.code();
        details.fieldsPresent(Set.of("status", "errorMessage", "code"));
        return ResponseEntity.status(409).body(ResultUtil.error(409, error.getMessage(), details));
    }

    @ExceptionHandler(RecommendOutfitUseCase.GroundingFailure.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> grounding(
            RecommendOutfitUseCase.GroundingFailure error) {
        var details = new ErrorResponse();
        details.invalidProductIds = error.invalid();
        details.fieldsPresent(Set.of("invalidProductIds"));
        return ResponseEntity.status(502).body(ResultUtil.error(502, error.getMessage(), details));
    }

    @ExceptionHandler(ProviderException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> provider(ProviderException error) {
        return error(error.status(), error.getMessage());
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> missing(Exception error) {
        return error(404, "Not found");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResultMessage<ErrorResponse>> other(Exception error) {
        org.slf4j.LoggerFactory.getLogger(getClass()).error("Request failed", error);
        return error(500, "Internal server error");
    }
}
