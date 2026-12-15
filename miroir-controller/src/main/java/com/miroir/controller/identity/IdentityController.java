package com.miroir.controller.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.*;
import com.miroir.application.identity.command.LoginCommand;
import com.miroir.application.identity.command.PublicLoginCommand;
import com.miroir.application.identity.command.ProfileCommand;
import com.miroir.application.identity.command.RegistrationCommand;
import com.miroir.application.identity.usecase.*;
import com.miroir.controller.identity.response.AccountResponse;
import com.miroir.controller.identity.response.AuthResponse;
import com.miroir.controller.identity.response.ProfileResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class IdentityController {

    private final IdentitySupport support;

    private final ResponseMapper responses;

    public IdentityController(
        IdentitySupport support,
        ResponseMapper responses
    ) {
        this.support = support;
        this.responses = responses;
    }

    @PostMapping("/api/auth/login")
    public ResultMessage<AuthResponse> login(@RequestBody PublicLoginCommand command) {
        com.miroir.application.shared.ApiFailure.require(
                command.accountType() != null,
                400,
                "accountType is required: CUSTOMER or SHOP_OWNER.");
        String role = switch (command.accountType()) {
            case "CUSTOMER" -> "user";
            case "SHOP_OWNER" -> "shop";
            default -> throw new com.miroir.application.shared.ApiFailure(
                    400, "accountType must be CUSTOMER or SHOP_OWNER.");
        };
        LoginCommand credentials = new LoginCommand(command.email(), command.password());
        return responses.result(
                support.login(credentials, role),
                AuthResponse.class,
                200);
    }

    @PostMapping("/api/user-auth/login")
    public ResultMessage<AuthResponse> userLogin(@RequestBody LoginCommand command) {
        return responses.result(
            new LoginUserUseCase(support).execute(command),
            AuthResponse.class,
            200
        );
    }

    @PostMapping("/api/shop-auth/login")
    public ResultMessage<AuthResponse> ownerLogin(@RequestBody LoginCommand command) {
        return responses.result(
            new LoginShopOwnerUseCase(support).execute(command),
            AuthResponse.class,
            200
        );
    }

    @PostMapping("/api/admin-auth/login")
    public ResultMessage<AuthResponse> adminLogin(@RequestBody LoginCommand command) {
        return responses.result(
            new LoginAdminUseCase(support).execute(command),
            AuthResponse.class,
            200
        );
    }

    @PostMapping("/api/user-auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<AuthResponse> userRegister(@RequestBody RegistrationCommand command) {
        return responses.result(
            new RegisterUserUseCase(support).execute(command),
            AuthResponse.class,
            201
        );
    }

    @PostMapping("/api/shop-auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<AuthResponse> ownerRegister(@RequestBody RegistrationCommand command) {
        return responses.result(
            new RegisterShopOwnerUseCase(support).execute(command),
            AuthResponse.class,
            201
        );
    }

    @GetMapping("/api/user-auth/me")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<AccountResponse> userMe(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var accountData = support.publicAccount(principal.id(), "user");
        AccountResponse accountResponse = responses.read(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponse);
    }

    @GetMapping("/api/admin-auth/me")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<AccountResponse> adminMe(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var accountData = support.publicAccount(principal.id(), "admin");
        AccountResponse accountResponse = responses.read(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponse);
    }

    @PutMapping("/api/users/me/profile")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ProfileResponse> profile(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody ProfileCommand command
    ) {
        return responses.result(
            support.profile(principal.id(), command, false),
            ProfileResponse.class,
            200
        );
    }

    @PatchMapping("/api/users/me/profile/skip")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ProfileResponse> skip(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        return responses.result(
            support.profile(principal.id(), null, true),
            ProfileResponse.class,
            200
        );
    }
}
