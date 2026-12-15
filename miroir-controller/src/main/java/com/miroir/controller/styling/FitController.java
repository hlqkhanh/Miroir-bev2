package com.miroir.controller.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.styling.FitSupport;
import com.miroir.application.styling.command.FitEventCommand;
import com.miroir.application.styling.command.FitFeedbackCommand;
import com.miroir.application.styling.command.FitRecommendationCommand;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.styling.response.FitEventResponse;
import com.miroir.controller.styling.response.FitFeedbackResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class FitController {

    private final FitSupport fit;

    private final ResponseMapper responses;

    public FitController(
        FitSupport fitSupport,
        ResponseMapper responseMapper
    ) {
        fit = fitSupport;
        responses = responseMapper;
    }

    @PostMapping("/api/fit/recommendations")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<com.miroir.domain.styling.FitModels.Recommendation> recommend(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody FitRecommendationCommand command
    ) {
        return ResultUtil.data(fit.recommend(principal.id(), command));
    }

    @PostMapping("/api/fit/events")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<FitEventResponse> event(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody FitEventCommand command
    ) {
        var fitEventData = fit.event(principal.id(), command);
        FitEventResponse fitEventResponse = responses.read(fitEventData, FitEventResponse.class);
        return ResultUtil.data(fitEventResponse, 201);
    }

    @PostMapping("/api/orders/me/{orderId}/fit-feedback")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<FitFeedbackResponse> feedback(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        @RequestBody FitFeedbackCommand command
    ) {
        var fitFeedbackData = fit.feedback(principal.id(), orderId, command);
        FitFeedbackResponse fitFeedbackResponse = responses.read(
            fitFeedbackData,
            FitFeedbackResponse.class
        );
        return ResultUtil.data(fitFeedbackResponse, 201);
    }
}
