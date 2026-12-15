package com.miroir.controller.returns;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.MediaPort;
import com.miroir.application.returns.ReturnSupport;
import com.miroir.application.returns.command.ReturnActionCommand;
import com.miroir.application.returns.command.ReturnFormCommand;
import com.miroir.application.returns.command.ReturnLineInput;
import com.miroir.application.returns.query.CaseFilterQuery;
import com.miroir.application.returns.usecase.RefundReturnUseCase;
import com.miroir.application.shared.*;
import com.miroir.controller.returns.response.DisputeResponse;
import com.miroir.controller.returns.response.ReturnResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
public class ReturnController {

    private final ReturnSupport returns;

    private final MediaPort media;

    private final JsonPort json;

    private final ResponseMapper responses;

    private final RefundReturnUseCase refundReturn;

    public ReturnController(
        ReturnSupport returns,
        MediaPort media,
        JsonPort json,
        ResponseMapper responses,
        RefundReturnUseCase refundReturn
    ) {
        this.returns = returns;
        this.media = media;
        this.json = json;
        this.responses = responses;
        this.refundReturn = refundReturn;
    }

    private List<com.miroir.application.media.EvidenceImage> images(List<MultipartFile> files) {
        if (files == null) return List.of();
        if (files.size() > 3) throw new ApiFailure(400, "Upload file limits were exceeded.");
        return files.stream()
                .filter(f -> !f.isEmpty())
                .map(
                        f -> {
                            var image = media.upload(HttpUploads.file(f));
                            return com.miroir.application.media.EvidenceImage.from(image);
                        })
                .toList();
    }

    @GetMapping("/api/orders/returns/me")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<ReturnResponse>> mine(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var returnData = returns.list(
            principal.id(),
            false,
            new com.miroir.application.returns.query.CaseFilterQuery(null, null)
        );
        List<ReturnResponse> returnResponses = responses.list(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponses);
    }

    @GetMapping("/api/orders/returns/me/{returnId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ReturnResponse> one(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId
    ) {
        var returnData = returns.scoped(principal.id(), false, returnId);
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PostMapping("/api/orders/returns/me/{orderId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ReturnResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            ReturnFormCommand.class
        );
        String user = principal.id();
        List<ReturnLineInput> items;
        try {
            items = RequestBinding.array(requestCommand.items(), ReturnLineInput.class);
            if (items.stream().anyMatch(Objects::isNull))
                throw new IllegalArgumentException("Return items must not be null.");
        } catch (Exception e) {
            throw new ApiFailure(400, "items must be valid JSON.");
        }
        var returnData = returns.create(
            user,
            orderId,
            items,
            str(requestCommand.reason()),
            str(requestCommand.reasonCode()),
            requestCommand,
            images(files)
        );
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse, 201);
    }

    @PostMapping("/api/orders/returns/{returnId}/shipment")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ReturnResponse> shipment(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            ReturnFormCommand.class
        );
        String user = principal.id();
        var returnData = returns.shipment(
            user,
            returnId,
            str(requestCommand.trackingCode()),
            images(files)
        );
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PostMapping("/api/orders/returns/{returnId}/disputes")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<DisputeResponse> escalate(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId,
        @RequestBody ReturnActionCommand command
    ) {
        var disputeData = returns.escalate(principal.id(), returnId, str(command.message()));
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse, 201);
    }

    @GetMapping({"/api/shop-orders/returns", "/api/shop-orders/returns/"})
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<ReturnResponse>> shop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), CaseFilterQuery.class);
        var returnData = returns.list(principal.id(), true, query);
        List<ReturnResponse> returnResponses = responses.list(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponses);
    }

    @GetMapping("/api/shop-orders/returns/{returnId}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ReturnResponse> shopOne(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId
    ) {
        var returnData = returns.scoped(principal.id(), true, returnId);
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PatchMapping("/api/shop-orders/returns/{returnId}/decision")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ReturnResponse> decision(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId,
        @RequestBody ReturnActionCommand command
    ) {
        var returnData = returns.decide(
            principal.id(),
            returnId,
            Boolean.TRUE.equals(command.approved()),
            str(command.reason()),
            str(command.instructions())
        );
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PatchMapping("/api/shop-orders/returns/{returnId}/received")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ReturnResponse> receive(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId
    ) {
        var returnData = returns.receive(principal.id(), returnId);
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PatchMapping("/api/shop-orders/returns/{returnId}/refund")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ReturnResponse> refund(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            ReturnFormCommand.class
        );
        String owner = principal.id();
        var attachments = images(files);
        var returnData = refundReturn.execute(
            owner,
            returnId,
            str(requestCommand.note()),
            attachments.isEmpty() ? null : attachments.getFirst()
        );
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }

    @PatchMapping("/api/admin/returns/{returnId}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ReturnResponse> admin(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String returnId,
        @RequestBody ReturnActionCommand command
    ) {
        var returnData = returns.adminDecide(
            principal.id(),
            returnId,
            Boolean.TRUE.equals(command.approved()),
            str(command.reason()),
            str(command.instructions())
        );
        ReturnResponse returnResponse = responses.read(returnData, ReturnResponse.class);
        return ResultUtil.data(returnResponse);
    }
}
