# Xác thực và phân quyền API bằng Spring Security

Ngày thực hiện: 05/12/2026. Baseline: `work/spring-security-baseline-20261205/`, gồm source/POM và jar trước thay đổi.

## Luồng hiện tại

```text
HTTP request
  → Spring Security filter chain / CORS / SecurityContext
  → BearerAccountAuthenticationFilter
  → AuthenticationManager (ProviderManager)
  → BearerAccountAuthenticationProvider
      → kiểm tra JWT theo profile user/shop/admin hiện có
      → đọc trạng thái tài khoản hiện tại từ DB
  → AuthenticatedAccount + ROLE_USER / ROLE_SHOP_OWNER / ROLE_ADMIN
  → phân quyền URL
  → MVC bind command hoặc multipart
  → @PreAuthorize
  → controller nhận @AuthenticationPrincipal
  → application/use case kiểm tra subscription, quyền sở hữu và nghiệp vụ
  → repository/transaction như trước
```

Ví dụ thật tại `miroir-controller/.../catalog/ShopProductController.java`:

```java
@PutMapping("/{id}")
@PreAuthorize("hasRole('SHOP_OWNER')")
public ResponseEntity<String> update(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @RequestBody ProductEditCommand command) {
    require(command.variants() == null
                    || command.variants().stream().noneMatch(Objects::isNull),
            400, "Variant items must not be null.");
    return out.send(200,
            m("success", true, "product", products.save(principal.id(), id, command)));
}
```

Không còn đọc header Authorization hoặc gọi `identity.authenticate()` trong controller. Có 136 phương thức được gắn `@PreAuthorize`, 107 tham số principal tại 26 controller. Những API chỉ cần kiểm tra role, không sử dụng thông tin tài khoản, không nhận thêm principal dư thừa. Đã bỏ 21 dependency injection chỉ phục vụ kiểm tra token.

## Các class bảo mật

Trong `miroir-controller/src/main/java/com/miroir/controller/security/`:

| Class | Trách nhiệm |
| --- | --- |
| `ApiSecurityConfig` | Bật method security, tạo AuthenticationManager và SecurityFilterChain, cấu hình CORS và stateless bearer-only authentication. |
| `ApiRoutePolicy` | Xác định profile xác thực cho namespace/endpoint hiện có; nhận diện endpoint optional. |
| `BearerAccountToken` | Yêu cầu xác thực gửi đến AuthenticationManager; credential được xóa sau xử lý. |
| `BearerAccountAuthenticationProvider` | Tích hợp bộ kiểm tra token/tài khoản hiện có với AuthenticationProvider; tạo authentication đã xác thực. |
| `BearerAccountAuthenticationFilter` | Xác thực một lần cho request protected/optional rồi gắn SecurityContext; chặn upload trước multipart parser. |
| `AuthenticatedAccount` | Principal có kiểu với ID, role và account snapshot đã kiểm tra. Không giữ JWT; toString không in document tài khoản/password hash. |
| `AccountRole` | Ánh xạ profile user/shop/admin sang authority tương ứng. |
| `ApiSecurityErrors` | Trả lỗi JSON theo contract hiện có, giữ thông báo đặc thù từng profile/payment. |

`GlobalExceptionHandler` xử lý AccessDeniedException từ method security thành JSON 403. Không có form login, HTTP Basic, redirect login, hoặc session lưu authentication. CSRF được tắt cho API dùng bearer header, không dùng cookie/session để xác thực. CORS chạy trước kiểm tra JWT và vẫn dùng OriginPolicy hiện tại.

Các controller có method security được bỏ final để Spring tạo proxy. Application và domain không import Spring Security. Controller/API là nơi kiểm tra role; ownership và subscription tiếp tục thuộc nghiệp vụ.

## Tương thích token và hành vi

- Không đổi JWT secret, claim, thời hạn hoặc endpoint đăng nhập/đăng ký. Token đang có tiếp tục dùng được.
- Profile user dùng userId/role=user; admin dùng adminId/role=admin và admin signing secret; shop dùng ownerId, kể cả token cũ không có role claim.
- AuthenticationProvider tái sử dụng `IdentitySupport.authenticate()` và SecurityPort để giữ chính xác quy tắc JWT hiện tại. Đây là engine dùng chung với các client/socket cũ; các REST controller không gọi engine trực tiếp nữa.
- Tài khoản được đọc và kiểm tra active mỗi request. Không cache kết quả xác thực theo JWT; khóa/xóa tài khoản có hiệu lực ở request kế tiếp.
- Với token sai profile, phản hồi 401 theo contract cũ được giữ. Một authentication đã thiết lập nhưng thiếu authority bị method security từ chối 403.
- Spring Security dọn SecurityContext sau request; không lưu bearer hoặc principal trong HTTP session.
- `MultipartAuthenticationFilter` cũ đã được thay thế bằng filter trong security chain, tránh xác thực hai lần. Subscription của shop khi upload sản phẩm vẫn được kiểm tra trước khi đọc multipart như trước.
- `ChatSupport.actorForAccount()` tạo actor từ ID đã xác thực và tiếp tục tìm shop trong nghiệp vụ. `actor(type, token)` vẫn phục vụ Socket.IO, chuyển tiếp sang cùng logic actor; Socket.IO trên server Netty không đổi giao thức.
- `PaymentController.billingAccount()` chỉ chuẩn bị dữ liệu billing/legacy migration; không kiểm tra token lần nữa.

Role shop không cho phép sửa sản phẩm của shop khác. `ProductSupport.owned`, `Product.requireShop`, kiểm tra quyền trên giỏ/đơn/chat/return/dispute và transaction/repository tiếp tục thực hiện như trước. Không đổi schema, collection, index resource hoặc nghiệp vụ thanh toán/tồn kho.

## Endpoint public và optional

Giữ nguyên các endpoint public hiện có: health, catalog/locations, đăng nhập/đăng ký/reset password, public try-on và đọc task, plans, PayOS webhook/status, stylist feedback. Endpoint đóng tài khoản shop bằng email/password trong body vẫn giữ cơ chế xác minh mật khẩu và rate limit hiện có.

`POST /api/stylist/recommend` tiếp tục nhận user tùy chọn: token user hợp lệ cung cấp principal; thiếu token, sai profile hoặc token hết hạn tiếp tục được xử lý như anonymous. Token hỏng gửi vào endpoint public không làm endpoint public bị chặn.

Không áp đặt role lên những endpoint trước đây public. `ControllerSecurityContractTest` đối chiếu toàn bộ mapping thực tế với policy, kiểm tra annotation và khả năng tạo proxy của controller để tránh bỏ sót hoặc bảo vệ nhầm API.

## Khác biệt có chủ đích về thứ tự trả lỗi

Request chưa xác thực tới API protected bị chặn trước khi bind/validate body. Vì vậy 5 ca kiểm tra gửi `variants: [null]` hoặc `items: [null]` mà thiếu token chuyển từ 400 sang 401. Bản cũ kiểm tra null item trước khi gọi hàm xác thực trong controller.

Request có token hợp lệ vẫn nhận các lỗi validation 400 như trước. Đây là thay đổi về thứ tự kiểm tra ở cổng API, không thay đổi payload hợp lệ hoặc nghiệp vụ. Không dùng code parse body trước xác thực để mô phỏng lại thứ tự cũ.

## Kiểm thử đã chạy

| Kiểm tra | Kết quả |
| --- | --- |
| Maven clean verify, có Mongo replica set local | 1.944 test, 0 failure/error/skipped |
| Test mới cho provider, MockMvc và toàn bộ mapping | 32 test qua |
| HTTP trước/sau trên hai DB clone local | 274 ca: 269 giống hoàn toàn, 5 khác biệt auth-before-validation đã assertion riêng |
| Frontend Java unit test + production build | 4 test qua, build thành công |
| Browser E2E | 42 nhóm qua |
| Điều hướng và invariant dữ liệu sau E2E | 5 và 4 kiểm tra qua |

Các test mới bao gồm principal injection, method security độc lập với rule URL, không tạo session/không rò context, CORS preflight/lỗi auth, upload sai định dạng chưa xác thực, token hết hạn/nbf/chữ ký sửa/sai signing key/sai role, admin secret riêng, tài khoản inactive/xóa/reactivate, anonymous/optional và quyền sở hữu khác shop.

HTTP regression giữ nguyên toàn bộ response sau khi chỉ chuẩn hóa ID/mã đơn/thời gian sinh tự động. Năm khác biệt được kiểm tra chính xác theo tên ca, status và thông báo 401; không bỏ qua các khác biệt khác. Hai DB clone được dọn sau kiểm tra. E2E dùng fake provider cho AI, try-on, upload và email; các workflow Java, JWT, Mongo transaction và Socket.IO chạy thật.

Không cần đổi source frontend vì cách gửi bearer/payload không đổi. `frontend-java` được build/test riêng; frontend gốc giữ nguyên.

Log/report:

- `work/security-final-verify.log`, `work/security-test-summary.json`
- `work/security-focused-tests.log`, `work/security-contract-tests.log`
- `work/security-audit.json`, `work/security-controller-inventory.json`
- `work/security-http/`, `work/security-http-run.log`
- `work/security-e2e/`, `work/security-e2e-run.log`
- `work/security-live-smoke.json`, `work/security-progress.json`
- `../miroir/work/security-frontend-unit.log`, `../miroir/work/security-frontend-build.log`
- Screenshot/trace: `../miroir/work/performance/security-e2e/`

Tham khảo cấu trúc chuẩn: [Spring Security authentication architecture](https://docs.spring.io/spring-security/reference/servlet/authentication/architecture.html), [method security](https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html), [CORS](https://docs.spring.io/spring-security/reference/servlet/integrations/cors.html).
