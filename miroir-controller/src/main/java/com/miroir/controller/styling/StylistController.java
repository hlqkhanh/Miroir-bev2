package com.miroir.controller.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.styling.FashionMemorySupport;
import com.miroir.application.styling.command.FashionFeedbackCommand;
import com.miroir.application.styling.command.OutfitRecommendationCommand;
import com.miroir.application.styling.usecase.RecommendOutfitUseCase;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.styling.response.FashionMemoryResponse;
import com.miroir.controller.styling.response.RecommendationResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stylist")
public class StylistController {

    private final RecommendOutfitUseCase recommend;

    private final FashionMemorySupport memory;

    private final ResponseMapper responses;

    public StylistController(
        RecommendOutfitUseCase recommendOutfitUseCase,
        FashionMemorySupport fashionMemorySupport,
        ResponseMapper responseMapper
    ) {
        recommend = recommendOutfitUseCase;
        memory = fashionMemorySupport;
        responses = responseMapper;
    }

    @PostMapping("/recommend")
    public ResultMessage<RecommendationResponse> recommend(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody(required = false) OutfitRecommendationCommand requestInput
    ) {
        return responses.result(
            recommend.execute(principal == null ? "" : principal.id(), requestInput),
            RecommendationResponse.class,
            200
        );
    }

    @PostMapping("/feedback")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<FashionMemoryResponse> feedback(
        @RequestBody FashionFeedbackCommand command
    ) {
        var fashionMemoryData = memory.feedback(command);
        FashionMemoryResponse fashionMemoryResponse = responses.read(
            fashionMemoryData,
            FashionMemoryResponse.class
        );
        return ResultUtil.data(fashionMemoryResponse, 201);
    }
}
