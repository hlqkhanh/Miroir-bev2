package com.miroir.controller.reporting;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.*;
import com.miroir.application.billing.command.PaymentCreationCommand;
import com.miroir.application.billing.command.PlanEditCommand;
import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.identity.command.ShopEditCommand;
import com.miroir.application.reporting.AdminSupport;
import com.miroir.application.reporting.query.AdminFilterQuery;
import com.miroir.controller.billing.response.GrantResponse;
import com.miroir.controller.billing.response.InvoiceResponse;
import com.miroir.controller.billing.response.PlanResponse;
import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.identity.response.AccountResponse;
import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final IdentitySupport identity;

    private final AdminSupport admin;

    private final BillingSupport billing;

    private final PaymentSupport payments;

    private final ResponseMapper responses;

    public AdminController(
        IdentitySupport identitySupport,
        AdminSupport adminSupport,
        BillingSupport billingSupport,
        PaymentSupport paymentSupport,
        ResponseMapper responseMapper
    ) {
        identity = identitySupport;
        admin = adminSupport;
        billing = billingSupport;
        payments = paymentSupport;
        responses = responseMapper;
    }

    @GetMapping("/shop-owners")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<AccountResponse>> owners(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), AdminFilterQuery.class);
        var accountData = admin.owners(query);
        List<AccountResponse> accountResponses = responses.list(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponses);
    }

    @PatchMapping("/shop-owners/{ownerId}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<AccountResponse> approve(@PathVariable String ownerId) {
        var accountData = admin.ownerStatus(ownerId, "active");
        AccountResponse accountResponse = responses.read(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponse);
    }

    @PatchMapping("/shop-owners/{ownerId}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<AccountResponse> reject(@PathVariable String ownerId) {
        var accountData = admin.ownerStatus(ownerId, "rejected");
        AccountResponse accountResponse = responses.read(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponse);
    }

    @PatchMapping("/shop-owners/{ownerId}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<AccountResponse> deactivate(@PathVariable String ownerId) {
        var accountData = admin.ownerStatus(ownerId, "inactive");
        AccountResponse accountResponse = responses.read(accountData, AccountResponse.class);
        return ResultUtil.data(accountResponse);
    }

    @GetMapping("/shops")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<ShopResponse>> shops(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), AdminFilterQuery.class);
        var shopData = admin.shops(query);
        List<ShopResponse> shopResponses = responses.list(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponses);
    }

    @PostMapping("/shops")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ShopResponse> createShop(@RequestBody ShopEditCommand command) {
        var shopData = admin.saveShop(null, command);
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse, 201);
    }

    @PutMapping("/shops/{shopId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ShopResponse> updateShop(
        @PathVariable String shopId,
        @RequestBody ShopEditCommand command
    ) {
        var shopData = admin.saveShop(shopId, command);
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse);
    }

    @DeleteMapping("/shops/{shopId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ShopResponse> deleteShop(@PathVariable String shopId) {
        var shopData = admin.saveShop(
            shopId,
            com.miroir.application.identity.command.ShopEditCommand.forStatus("inactive")
        );
        ShopResponse shopResponse = responses.read(shopData, ShopResponse.class);
        return ResultUtil.data(shopResponse);
    }

    @GetMapping("/shops/{shopId}/products")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<ProductResponse>> products(
        @PathVariable String shopId,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(queryInput.getParameterMap(), AdminFilterQuery.class);
        var productData = admin.products(shopId, query);
        List<ProductResponse> productResponses = responses.list(productData, ProductResponse.class);
        return ResultUtil.data(productResponses);
    }

    @PostMapping("/shops/{shopId}/products")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ProductResponse> createProduct(
        @PathVariable String shopId,
        @RequestBody ProductEditCommand command
    ) {
        require(
            command.variants() == null || command.variants().stream().noneMatch(Objects::isNull),
            400,
            "Variant items must not be null."
        );
        var productData = admin.saveProduct(shopId, null, command);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse, 201);
    }

    @PutMapping("/products/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ProductResponse> updateProduct(
        @PathVariable String productId,
        @RequestBody ProductEditCommand command
    ) {
        require(
            command.variants() == null || command.variants().stream().noneMatch(Objects::isNull),
            400,
            "Variant items must not be null."
        );
        var productData = admin.saveProduct(null, productId, command);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @DeleteMapping("/products/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ProductResponse> trashedProduct(@PathVariable String productId) {
        var productData = admin.saveProduct(
            null,
            productId,
            com.miroir.application.catalog.command.ProductEditCommand.forStatus("trashed")
        );
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PatchMapping("/products/{productId}/archive")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ProductResponse> archivedProduct(@PathVariable String productId) {
        var productData = admin.saveProduct(
            null,
            productId,
            com.miroir.application.catalog.command.ProductEditCommand.forStatus("archived")
        );
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @PatchMapping("/products/{productId}/restore")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<ProductResponse> draftProduct(@PathVariable String productId) {
        var productData = admin.saveProduct(
            null,
            productId,
            com.miroir.application.catalog.command.ProductEditCommand.forStatus("draft")
        );
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @GetMapping("/payment-plans")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<PlanResponse>> plans() {
        var planData = billing.plans();
        List<PlanResponse> planResponses = responses.list(planData, PlanResponse.class);
        return ResultUtil.data(planResponses);
    }

    @PutMapping("/payment-plans/{planCode}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<PlanResponse> updatePlan(
        @PathVariable String planCode,
        @RequestBody PlanEditCommand command
    ) {
        var planData = admin.updatePlan(planCode, command);
        PlanResponse planResponse = responses.read(planData, PlanResponse.class);
        return ResultUtil.data(planResponse);
    }

    @GetMapping("/billing-invoices")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<List<InvoiceResponse>> invoices() {
        var invoiceData = admin.invoices();
        List<InvoiceResponse> invoiceResponses = responses.list(invoiceData, InvoiceResponse.class);
        return ResultUtil.data(invoiceResponses);
    }

    @PostMapping("/shop-owners/{ownerId}/grant-plan")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<GrantResponse> grant(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String ownerId,
        @RequestBody PaymentCreationCommand command
    ) {
        var grantData = payments.grant(
            ownerId,
            str(command.planCode()),
            "admin_grant",
            principal.id()
        );
        GrantResponse grantResponse = responses.read(grantData, GrantResponse.class);
        return ResultUtil.data(grantResponse, 201);
    }
}
