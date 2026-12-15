package com.miroir.controller.identity;

import com.miroir.application.identity.PasswordResetSupport;
import com.miroir.application.identity.command.PasswordResetCommand;
import com.miroir.controller.identity.response.ResetResponse;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth/password-reset")
public final class PasswordResetController {

    private final PasswordResetSupport reset;

    private final ResponseMapper responses;

    public PasswordResetController(
        PasswordResetSupport reset,
        ResponseMapper responses
    ) {
        this.reset = reset;
        this.responses = responses;
    }

    @PostMapping("/request")
    public ResultMessage<ResetResponse> request(@RequestBody PasswordResetCommand command) {
        return responses.result(reset.request(command), ResetResponse.class, 200);
    }

    @PostMapping("/verify")
    public ResultMessage<ResetResponse> verify(@RequestBody PasswordResetCommand command) {
        return responses.result(reset.verify(command), ResetResponse.class, 200);
    }

    @PostMapping("/confirm")
    public ResultMessage<ResetResponse> confirm(@RequestBody PasswordResetCommand command) {
        return responses.result(reset.confirm(command), ResetResponse.class, 200);
    }
}
