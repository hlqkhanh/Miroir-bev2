package com.miroir.controller.identity;

import com.miroir.application.identity.command.OwnerDeletionCommand;
import com.miroir.application.identity.usecase.DeleteShopOwnerAccountUseCase;
import com.miroir.controller.shared.RequestRateLimits;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;

import org.springframework.web.bind.annotation.*;

@RestController
public final class OwnerAccountController {

    private final DeleteShopOwnerAccountUseCase deletion;

    private final ResponseMapper responses;

    private final RequestRateLimits limits;

    public OwnerAccountController(
        DeleteShopOwnerAccountUseCase deleteShopOwnerAccountUseCase,
        ResponseMapper responseMapper,
        RequestRateLimits limits
    ) {
        deletion = deleteShopOwnerAccountUseCase;
        responses = responseMapper;
        this.limits = limits;
    }

    @DeleteMapping("/api/shop-auth/account")
    public ResultMessage<Void> delete(
        @RequestBody OwnerDeletionCommand command,
        jakarta.servlet.http.HttpServletRequest request
    ) {
        limits.check("owner-delete", request.getRemoteAddr(), 10, 900000);
        return responses.result(deletion.execute(command), Void.class, 200);
    }
}
