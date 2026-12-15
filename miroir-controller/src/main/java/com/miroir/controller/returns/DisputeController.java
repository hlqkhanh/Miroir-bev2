package com.miroir.controller.returns;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.MediaPort;
import com.miroir.application.returns.DisputeSupport;
import com.miroir.application.returns.command.DisputeEditCommand;
import com.miroir.application.returns.query.CaseFilterQuery;
import com.miroir.application.shared.*;
import com.miroir.controller.returns.response.DisputeResponse;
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
public class DisputeController {

    private final DisputeSupport disputes;

    private final MediaPort media;

    private final ResponseMapper responses;

    public DisputeController(
        DisputeSupport disputes,
        MediaPort media,
        ResponseMapper responses
    ) {
        this.disputes = disputes;
        this.media = media;
        this.responses = responses;
    }

    private List<com.miroir.domain.returns.model.Dispute.Attachment> images(
        List<MultipartFile> files
    ) {
        if (files == null) return List.of();
        if (files.size() > 3) throw new ApiFailure(400, "Upload file limits were exceeded.");
        return files.stream()
                .filter(f -> !f.isEmpty())
                .map(
                        f -> {
                            var image = media.upload(HttpUploads.file(f));
                            return new com.miroir.domain.returns.model.Dispute.Attachment(
                                    image.url(), image.publicId());
                        })
                .toList();
    }

    @GetMapping("/api/orders/disputes/me")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<DisputeResponse>> listCustomer(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), CaseFilterQuery.class);
        var disputeData = disputes.list("customer", principal.id(), query);
        List<DisputeResponse> disputeResponses = responses.list(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponses);
    }

    @GetMapping("/api/orders/disputes/me/{disputeId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<DisputeResponse> getCustomer(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId
    ) {
        var disputeData = disputes.scoped("customer", principal.id(), disputeId);
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }

    @PostMapping("/api/orders/disputes/me/{disputeId}/messages")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<DisputeResponse> replyCustomer(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            DisputeEditCommand.class
        );
        String id = principal.id();
        var disputeData = disputes.reply(
            "customer",
            id,
            disputeId,
            str(requestCommand.message()),
            images(files)
        );
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }

    @GetMapping("/api/shop-orders/disputes/all")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<DisputeResponse>> listShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), CaseFilterQuery.class);
        var disputeData = disputes.list("shop", principal.id(), query);
        List<DisputeResponse> disputeResponses = responses.list(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponses);
    }

    @GetMapping("/api/shop-orders/disputes/{disputeId}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<DisputeResponse> getShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId
    ) {
        var disputeData = disputes.scoped("shop", principal.id(), disputeId);
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }

    @PostMapping("/api/shop-orders/disputes/{disputeId}/messages")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<DisputeResponse> replyShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            DisputeEditCommand.class
        );
        String id = principal.id();
        var disputeData = disputes.reply(
            "shop",
            id,
            disputeId,
            str(requestCommand.message()),
            images(files)
        );
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }

    @GetMapping("/api/admin/disputes")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<DisputeResponse>> listAdmin(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), CaseFilterQuery.class);
        var disputeData = disputes.list("admin", principal.id(), query);
        List<DisputeResponse> disputeResponses = responses.list(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponses);
    }

    @GetMapping("/api/admin/disputes/{disputeId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<DisputeResponse> getAdmin(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId
    ) {
        var disputeData = disputes.scoped("admin", principal.id(), disputeId);
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }

    @PostMapping("/api/orders/me/{orderId}/disputes")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<DisputeResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String orderId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            DisputeEditCommand.class
        );
        String id = principal.id();
        var disputeData = disputes.create(id, orderId, str(requestCommand.message()), images(files));
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse, 201);
    }

    @PatchMapping("/api/admin/disputes/{disputeId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<DisputeResponse> update(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String disputeId,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            DisputeEditCommand.class
        );
        String id = principal.id();
        var disputeData = disputes.update(id, disputeId, requestCommand, images(files));
        DisputeResponse disputeResponse = responses.read(disputeData, DisputeResponse.class);
        return ResultUtil.data(disputeResponse);
    }
}
