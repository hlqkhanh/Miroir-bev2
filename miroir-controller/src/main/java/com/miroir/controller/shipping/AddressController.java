package com.miroir.controller.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shipping.AddressSupport;
import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;
import com.miroir.controller.shipping.response.AddressResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/users/me/addresses")
public class AddressController {

    private final AddressSupport addresses;

    private final ResponseMapper responses;

    public AddressController(
        AddressSupport addresses,
        ResponseMapper responses
    ) {
        this.addresses = addresses;
        this.responses = responses;
    }

    @GetMapping
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<List<AddressResponse>> list(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(required = false) String addressVersion
    ) {
        var addressData = addresses.list(principal.id(), "v2".equals(addressVersion));
        List<AddressResponse> addressResponses = responses.list(addressData, AddressResponse.class);
        return ResultUtil.data(addressResponses);
    }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<AddressResponse> create(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody AddressEditCommand command
    ) {
        var addressData = addresses.save(principal.id(), null, command);
        AddressResponse addressResponse = responses.read(addressData, AddressResponse.class);
        return ResultUtil.data(addressResponse, 201);
    }

    @PutMapping("/{addressId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<AddressResponse> update(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String addressId,
        @RequestBody AddressEditCommand command
    ) {
        var addressData = addresses.save(principal.id(), addressId, command);
        AddressResponse addressResponse = responses.read(addressData, AddressResponse.class);
        return ResultUtil.data(addressResponse);
    }

    @PatchMapping("/{addressId}/default")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<AddressResponse> defaultAddress(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String addressId
    ) {
        var addressData = addresses.defaultAddress(principal.id(), addressId);
        AddressResponse addressResponse = responses.read(addressData, AddressResponse.class);
        return ResultUtil.data(addressResponse);
    }

    @DeleteMapping("/{addressId}")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<AddressResponse> remove(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String addressId
    ) {
        String user = principal.id();
        var row = addresses.remove(user, addressId);
        AddressResponse responseData = responses.read(row, AddressResponse.class);
        return ResultUtil.data(responseData);
    }
}
