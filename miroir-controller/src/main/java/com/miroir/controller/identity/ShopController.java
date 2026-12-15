package com.miroir.controller.identity;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.*;
import com.miroir.application.identity.command.ShopEditCommand;
import com.miroir.application.media.MediaPort;
import com.miroir.application.shared.*;
import com.miroir.controller.identity.response.ShopQrResponse;
import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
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
@RequestMapping("/api/shops")
public class ShopController {

    private final IdentitySupport identity;

    private final ShopSupport shops;

    private final MediaPort media;

    private final ResponseMapper responses;

    public ShopController(
        IdentitySupport identitySupport,
        ShopSupport shopSupport,
        MediaPort mediaPort,
        ResponseMapper responseMapper
    ) {
        identity = identitySupport;
        shops = shopSupport;
        media = mediaPort;
        responses = responseMapper;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<List<ShopResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal
    ) {
        var shopData = shops.list(principal.id());
        List<ShopResponse> shopResponses = responses.list(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponses);
    }

    @PostMapping({"", "/"})
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ShopResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody ShopEditCommand command
    ) {
        var shopData = shops.create(principal.id(), command);
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse, 201);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopResponse> update(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @RequestBody ShopEditCommand command
    ) {
        var shopData = shops.update(principal.id(), id, command);
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopResponse> remove(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var shopData = shops.update(
            principal.id(),
            id,
            com.miroir.application.identity.command.ShopEditCommand.forStatus("inactive")
        );
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse);
    }

    @PostMapping("/me/payment-qr")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ShopQrResponse> qr(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestPart(value = "image", required = false) MultipartFile file
    ) {
        String owner = principal.id();
        if (file == null || file.isEmpty()) throw new ApiFailure(400, "QR image is required.");
        var shop = shops.ownerShop(owner);
        var image = media.upload(HttpUploads.file(file));
        var bank = shop.bank();
        var input =
                new com.miroir.application.identity.command.BankTransferInput(
                        bank.enabled(),
                        bank.bankName(),
                        bank.accountHolder(),
                        bank.accountNumber(),
                        str(image.url()),
                        str(image.publicId()));
        return ResultUtil.data(
            new ShopQrResponse(
                responses.read(
                    shops.update(owner, shop.id(), ShopEditCommand.forPaymentSettings(input)),
                    ShopResponse.class
                ),
                image.url(),
                image.publicId()
            )
        );
    }
}
