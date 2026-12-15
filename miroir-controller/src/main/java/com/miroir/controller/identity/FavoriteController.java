package com.miroir.controller.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.*;
import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class FavoriteController {

    private final FavoriteSupport favorites;

    private final ResponseMapper responses;

    public FavoriteController(
        FavoriteSupport favoriteSupport,
        ResponseMapper responseMapper
    ) {
        favorites = favoriteSupport;
        responses = responseMapper;
    }

    @GetMapping("/api/users/me/favorites")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<ProductResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var productData = favorites.list(principal.id());
        List<ProductResponse> productResponses = responses.list(productData, ProductResponse.class);
        return ResultUtil.data(productResponses);
    }

    @PostMapping("/api/users/me/favorites/{productId}/toggle")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<String>> toggle(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String productId
    ) {
        var stringData = favorites.toggle(principal.id(), productId);
        List<String> stringResponses = responses.list(stringData, String.class);
        return ResultUtil.data(stringResponses);
    }

    @DeleteMapping({"/api/users/me", "/api/users/me/account"})
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<Void> delete(@AuthenticationPrincipal AuthenticatedAccount principal) {
        favorites.deleteUser(principal.id());
        return ResultUtil.of(true, "Account and personal data deleted successfully.", 200, null);
    }
}
