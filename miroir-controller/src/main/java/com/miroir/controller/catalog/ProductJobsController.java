package com.miroir.controller.catalog;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.*;
import com.miroir.application.catalog.command.AiUpdateCommand;
import com.miroir.application.reporting.AdminWorkbookSupport;
import com.miroir.application.shared.*;
import com.miroir.controller.catalog.response.AiJobResponse;
import com.miroir.controller.catalog.response.ImportJobResponse;
import com.miroir.controller.catalog.response.ProductImportResponse;
import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
public class ProductJobsController {

    private final ProductSupport products;

    private final CatalogSupport catalog;

    private final ProductImportSupport imports;

    private final AiUpdateSupport ai;

    private final AdminWorkbookSupport admin;

    private final ResponseMapper responses;

    public ProductJobsController(
        ProductSupport productSupport,
        CatalogSupport catalogSupport,
        ProductImportSupport productImportSupport,
        AiUpdateSupport aiUpdateSupport,
        AdminWorkbookSupport admin,
        ResponseMapper responseMapper
    ) {
        products = productSupport;
        catalog = catalogSupport;
        imports = productImportSupport;
        ai = aiUpdateSupport;
        this.admin = admin;
        responses = responseMapper;
    }

    private UseCaseRequest.Upload file(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ApiFailure(400, "file is required.");
        if (file.getSize() > 20 * 1024 * 1024)
            throw new ApiFailure(400, "Uploaded file is too large.");
        if (!"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        .equals(file.getContentType())
                && (file.getOriginalFilename() == null
                        || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")))
            throw new ApiFailure(400, "Only .xlsx files are allowed.");
        return HttpUploads.file(file);
    }

    private ResponseEntity<byte[]> download(
        String name,
        byte[] data
    ) {
        return ResponseEntity.ok().contentType(
            MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            )
        )
            .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
            .body(data);
    }

    @GetMapping("/api/shop-products/import-template")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<byte[]> template() {
        return download("miroir-product-import-template.xlsx", imports.template());
    }

    @PostMapping("/api/shop-products/import")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ResultMessage<ProductImportResponse>> importFile(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestPart(value = "file", required = false) MultipartFile uploadedFile
    ) {
        String owner = principal.id();
        products.activeOwner(owner);
        var job = responses.read(
            imports.importFile(owner, file(uploadedFile)),
            ProductImportResponse.class
        );
        return ResponseEntity.status("failed".equals(job.status) ? 400 : 201).body(
            ResultUtil.of(
                !"failed".equals(job.status),
                (!"failed".equals(job.status) ? "success" : "Request failed"),
                "failed".equals(job.status) ? 400 : 201,
                job
            )
        );
    }

    @GetMapping("/api/shop-products/import-jobs/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ImportJobResponse> importJob(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var importJobData = imports.get(principal.id(), id);
        ImportJobResponse importJobResponse = responses.read(importJobData, ImportJobResponse.class);
        return ResultUtil.data(importJobResponse);
    }

    @PostMapping("/api/shop-products/update-ai")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<AiJobResponse> updateAi(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody AiUpdateCommand command
    ) {
        String owner = principal.id();
        products.activeOwner(owner);
        var aiJobData = ai.create(owner, command);
        AiJobResponse aiJobResponse = responses.read(aiJobData, AiJobResponse.class);
        return ResultUtil.data(aiJobResponse);
    }

    @GetMapping("/api/shop-products/ai-jobs/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<AiJobResponse> aiJob(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var aiJobData = ai.get(principal.id(), id);
        AiJobResponse aiJobResponse = responses.read(aiJobData, AiJobResponse.class);
        return ResultUtil.data(aiJobResponse);
    }

    @DeleteMapping("/api/shop-products/{id}/permanent")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ProductResponse> permanent(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var productData = products.hardDelete(principal.id(), id);
        ProductResponse productResponse = responses.read(productData, ProductResponse.class);
        return ResultUtil.data(productResponse);
    }

    @GetMapping("/api/admin/shops/{shopId}/products/export")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> export(
        @PathVariable String shopId,
        @RequestParam(defaultValue = "all") String mode
    ) {
        return download("miroir-admin-products-" + shopId + ".xlsx", admin.export(shopId, mode));
    }

    @PostMapping("/api/admin/shops/{shopId}/products/import")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResultMessage<ProductImportResponse>> adminImport(
        @PathVariable String shopId,
        @RequestPart(value = "file", required = false) MultipartFile uploadedFile
    ) {
        var job = responses.read(
            admin.importFile(shopId, file(uploadedFile)),
            ProductImportResponse.class
        );
        return ResponseEntity.status("failed".equals(job.status) ? 400 : 201).body(
            ResultUtil.of(
                !"failed".equals(job.status),
                (!"failed".equals(job.status) ? "success" : "Request failed"),
                "failed".equals(job.status) ? 400 : 201,
                job
            )
        );
    }
}
