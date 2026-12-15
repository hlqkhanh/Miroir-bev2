package com.miroir.controller.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.media.MediaPort;
import com.miroir.controller.identity.response.ProfileResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class UserMediaController {

    private final IdentitySupport identity;

    private final MediaPort media;

    private final ResponseMapper responses;

    public UserMediaController(
        IdentitySupport identity,
        MediaPort media,
        ResponseMapper responses
    ) {
        this.identity = identity;
        this.media = media;
        this.responses = responses;
    }

    @PostMapping("/api/users/me/profile-photo")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ProfileResponse> photo(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestPart("image") MultipartFile image
    ) {
        var user = principal.account();
        var uploaded = media.upload(HttpUploads.file(image));
        var result = responses.payload(
            identity.profile(
                user.id(),
                com.miroir.application.identity.command.ProfileCommand.forMedia(
                    str(uploaded.url()),
                    str(uploaded.publicId())
                ),
                false
            ),
            ProfileResponse.class
        );
        result.imageUrl = uploaded.url();
        result.imagePublicId = uploaded.publicId();
        result.includeFields("imageUrl", "imagePublicId");
        return ResultUtil.data(result);
    }
}
