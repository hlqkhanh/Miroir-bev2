# Nhận command/query trực tiếp

Ngày thực hiện: 05/12/2026. Baseline: `work/direct-command-baseline-20261205/`, gồm source trước thay đổi và `before.jar`.

## Thiết kế hiện tại

Input có cấu trúc HTTP trùng với input application được Jackson đọc trực tiếp thành command/query. Không tạo thêm request và mapper chỉ để sao chép field:

```text
JSON → command → application/use case → domain/repository → adapter
Query/form → RequestBinding → command/query → application
```

Ví dụ trong `ShopProductController.update()`:

```java
@PutMapping("/{id}")
public ResponseEntity<String> update(
        @RequestHeader(value = "Authorization", required = false) String token,
        @PathVariable String id,
        @RequestBody ProductEditCommand command) {
    // Giữ kiểm tra phần tử null như trước khi mapper được loại bỏ.
    require(command.variants() == null
                    || command.variants().stream().noneMatch(Objects::isNull),
            400, "Variant items must not be null.");
    return out.send(200,
            m("success", true, "product", products.save(owner(token), id, command)));
}
```

`ProductEditCommand` vẫn nằm trong application và có field Java thuần như String, Double, List<VariantInput>. Controller phụ thuộc application; application không import controller, Spring hoặc Jackson. Object con cũng được bind trực tiếp, không map vòng qua một DTO con tương ứng.

Đã kiểm tra cấu trúc của cả 50 cặp input trước khi chuyển: tên, thứ tự và kiểu field khớp nhau sau khi thay DTO con bằng input con tương ứng. Đã bỏ 50 DTO và 8 mapper dư thừa. Hai mapper còn lại được đổi tên theo đúng trách nhiệm:

- `CheckoutRequestMapper`: ghép principal đã xác thực, xử lý alias tên người nhận, chuyển quantity, shipping selection và mặc định của checkout. Không nhận `CheckoutCommand` trực tiếp từ client vì command có user ID và các dữ liệu nội bộ đã được chuyển đổi.
- `PaymentWebhookMapper`: chuyển request webhook có signed data và unknown extension sang `PaymentWebhookCommand`, giữ dữ liệu cần xác minh chữ ký PayOS.

Chỉ còn 5 DTO transport: `CheckoutRequest`, `CheckoutRecipientRequest`, `CheckoutBuyNowItemRequest`, `CheckoutShippingRequest`, `PaymentWebhookRequest`. Không có DTO bọc command, deserializer tùy biến hay wrapper HttpField/InputField.

## Giữ hành vi HTTP

- URL, HTTP method, response và cấu trúc payload giữ như baseline ngay trước lần refactor này.
- Cập nhật thiếu/null giữ giá trị cũ; chuỗi/mảng rỗng, false và 0 tiếp tục là giá trị rõ ràng, chịu validation nghiệp vụ như trước.
- Không thay đổi mặc định checkout/cart của vòng trước. Không chấp nhận thêm hoặc từ chối thêm kiểu JSON trong lần chuyển sang command này.
- Field không thuộc contract tiếp tục bị bỏ qua. MVC dùng cấu hình Jackson của Spring Boot; `RequestBinding` tắt FAIL_ON_UNKNOWN_PROPERTIES rõ ràng cho query/form, thay cho annotation ignoreUnknown trên các DTO đã xóa.
- Query/form lặp tên tiếp tục lấy giá trị đầu tiên. Chuỗi JSON chứa items trong multipart return được đọc thẳng thành ReturnLineInput.
- Các kiểm tra phần tử null trước đây nằm trong mapper được giữ tại controller, gồm cả thứ tự trả lỗi trước xác thực đối với product và buy-now preview. Request trả hàng có null item vẫn trả lỗi JSON 400 như trước.
- Các DELETE riêng cho giá vốn/ảnh và kiểm tra quyền vẫn giữ nguyên.

Không sửa source application, domain, infrastructure, POM hoặc resource database trong lần refactor này. Chỉ thay lớp nhận input, cập nhật test và công cụ kiểm tra. Generic input snapshot reader vẫn chỉ phục vụ document/import/fixture, không nằm trên đường bind JSON HTTP.

## Frontend

Không cần đổi payload vì contract HTTP không thay đổi. Đã kiểm tra `../miroir/frontend-java` bằng unit test và production build, rồi dùng production build này để chạy browser E2E. Không chỉnh source `../miroir/frontend` hoặc `../miroir/frontend-java` trong lần refactor này.

## Bằng chứng kiểm thử

| Kiểm tra | Kết quả cuối cùng |
| --- | --- |
| Maven clean verify, có Mongo replica set local | 1.912 test, 0 failure/error/skipped |
| Frontend Java unit test và production build | 4 test qua, build thành công |
| HTTP trước/sau, gồm negative case và unknown field | 218/218 kết quả giống nhau |
| Browser E2E | 42 nhóm qua |
| Điều hướng / invariant dữ liệu | 5 / 4 kiểm tra qua |
| Audit source | 465 file main Java; 5 DTO transport, 2 mapper; không đổi route/POM/resource DB |

Đã chạy bản jar cuối ở API 5003 / Socket.IO 5004 với cấu hình thật; smoke chỉ đọc health/catalog, CORS frontend Java và Socket.IO handshake thành công. Không gọi provider tính phí; worker và khởi tạo index vẫn tắt. Process test và fake provider đã dừng; container Mongo local dừng và giữ fixture.

Kết quả cuối cùng được ghi tại `work/direct-command-progress.json` sau khi hoàn tất kiểm thử. Các log/report:

- `work/direct-command-final-verify.log`, `work/direct-command-test-summary.json`: clean verify Java với Mongo replica set localhost.
- `work/direct-command-audit.json`: kiểm tra source, route và tài nguyên database so với baseline.
- `work/direct-command-http/`: đối chiếu HTTP trên hai database clone local, chuẩn hóa chỉ ID/mã đơn/thời gian sinh tự động; assertion yêu cầu toàn bộ response trước/sau giống nhau.
- `work/direct-command-http-run.log`: kết quả chạy `tools/direct-command-http-regression.cjs`.
- `work/direct-command-live-smoke.json`: health/catalog/CORS/Socket.IO và hash của jar đang chạy.
- `work/direct-command-e2e/`, `work/direct-command-e2e-run.log`: kết quả E2E và invariant dữ liệu.
- `../miroir/work/direct-command-frontend-unit.log`, `../miroir/work/direct-command-frontend-build.log`.
- Screenshot và trace browser: `../miroir/work/performance/direct-command-e2e/`.

HTTP regression bổ sung kiểm tra unknown field ở root/object con/query, null item trong product/preview/multipart, và request chưa xác thực có null item. Test bind trực tiếp còn kiểm tra null/missing/empty/zero/false và các kiểu JSON không tương thích trên 50 input.

E2E dùng MongoDB local và fake provider cho AI/try-on/upload/email; transaction, use case, repository, JWT và Socket.IO chạy thật. Không thực hiện giao dịch thanh toán hay gọi provider tính phí thật. Dữ liệu tài khoản test, ảnh chụp và trace chỉ nằm trong thư mục work.

Việc dọn các thư mục DTO/mapper trống bị cơ chế duyệt tự động chặn, không nêu lý do chi tiết; các thư mục trống được giữ lại. Các file Java dư thừa đã được loại bỏ, không ảnh hưởng build/runtime.
