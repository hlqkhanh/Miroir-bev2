package com.miroir.controller.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.styling.TryOnSupport;
import com.miroir.application.styling.command.TryOnCommand;
import com.miroir.application.styling.command.TryOnUploads;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.styling.response.TryOnResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
@RequestMapping("/api/tryon")
public class TryOnController {

    private final TryOnSupport tryon;

    private final ResponseMapper responses;

    public TryOnController(
        TryOnSupport tryOnSupport,
        ResponseMapper responseMapper
    ) {
        tryon = tryOnSupport;
        responses = responseMapper;
    }

    private UseCaseRequest.Upload file(MultipartFile file) {
        return file == null || file.isEmpty() ? null : HttpUploads.file(file);
    }

    @PostMapping({"", "/"})
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<TryOnResponse> create(
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "modelImage", required = false) MultipartFile modelImage,
        @RequestPart(value = "image", required = false) MultipartFile image,
        @RequestPart(value = "dressImage", required = false) MultipartFile dressImage,
        @RequestPart(value = "upperImage", required = false) MultipartFile upperImage,
        @RequestPart(value = "lowerImage", required = false) MultipartFile lowerImage
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            TryOnCommand.class
        );
        return responses.result(
            tryon.create(
                null,
                "public",
                requestCommand,
                new TryOnUploads(
                    file(modelImage),
                    file(image),
                    file(dressImage),
                    file(upperImage),
                    file(lowerImage)
                )
            ),
            TryOnResponse.class,
            201
        );
    }

    @PostMapping("/catalog")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<TryOnResponse> catalog(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "modelImage", required = false) MultipartFile modelImage,
        @RequestPart(value = "image", required = false) MultipartFile image,
        @RequestPart(value = "dressImage", required = false) MultipartFile dressImage,
        @RequestPart(value = "upperImage", required = false) MultipartFile upperImage,
        @RequestPart(value = "lowerImage", required = false) MultipartFile lowerImage
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            TryOnCommand.class
        );
        var user = principal.account();
        return responses.result(
            tryon.create(
                user.id(),
                "catalog",
                requestCommand,
                new TryOnUploads(
                    file(modelImage),
                    file(image),
                    file(dressImage),
                    file(upperImage),
                    file(lowerImage)
                )
            ),
            TryOnResponse.class,
            201
        );
    }

    @PostMapping("/custom")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<TryOnResponse> custom(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "modelImage", required = false) MultipartFile modelImage,
        @RequestPart(value = "image", required = false) MultipartFile image,
        @RequestPart(value = "dressImage", required = false) MultipartFile dressImage,
        @RequestPart(value = "upperImage", required = false) MultipartFile upperImage,
        @RequestPart(value = "lowerImage", required = false) MultipartFile lowerImage
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            TryOnCommand.class
        );
        var user = principal.account();
        return responses.result(
            tryon.create(
                user.id(),
                "custom",
                requestCommand,
                new TryOnUploads(
                    file(modelImage),
                    file(image),
                    file(dressImage),
                    file(upperImage),
                    file(lowerImage)
                )
            ),
            TryOnResponse.class,
            201
        );
    }

    @GetMapping("/{taskId}")
    public ResultMessage<TryOnResponse> status(@PathVariable String taskId) {
        return responses.result(tryon.status(taskId), TryOnResponse.class, 200);
    }
}
