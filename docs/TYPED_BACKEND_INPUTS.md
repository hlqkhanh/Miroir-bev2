# Typed backend inputs

> Tài liệu lịch sử của lượt thêm DTO/command. Các bridge `legacyInput()` mô tả bên dưới đã được loại bỏ trong lượt tiếp theo; xem [typed processing hiện tại](TYPED_PROCESSING.md).

> DTO hiện đã được Jackson bind trực tiếp và chỉ tạo command/query khi gọi mapper; xem [thiết kế DTO hiện tại](DIRECT_DTO_BINDING.md).

Sau checkout, các đầu vào HTTP còn lại đã có DTO và application command/query riêng.
JSON từ frontend vẫn phẳng như trước; không thêm object `command` vào API.

## Phạm vi

| Nghiệp vụ | Kiểu đầu vào chính |
| --- | --- |
| Login/register/đóng tài khoản | LoginCommand, RegistrationCommand, OwnerDeletionCommand |
| OTP và profile | PasswordResetCommand, ProfileCommand, MeasurementsInput |
| Shop và thanh toán ngân hàng | ShopEditCommand, ContactInput, BankTransferInput |
| Catalog/variant/review/job AI | ProductEditCommand, VariantInput, ProductReviewCommand, AiUpdateCommand |
| Giỏ/đơn hàng/preview/phí vận chuyển | CartItemCommand, CartAddressCommand, OrderActionCommand, BuyNowPreviewCommand, ShippingRatesCommand; CheckoutCommand giữ từ vòng trước |
| Chat | OpenConversationCommand, SendMessageCommand, ConversationPageQuery |
| Địa chỉ/cấu hình giao hàng | AddressEditCommand, ShippingConfigurationCommand, PickupAddressInput, CredentialsInput |
| Billing | PaymentCreationCommand, PlanEditCommand, PaymentWebhookCommand |
| Fit/stylist/try-on | FitRecommendationCommand, FitEventCommand, FitFeedbackCommand, FashionFeedbackCommand, OutfitRecommendationCommand, TryOnCommand, TryOnUploads |
| Return/dispute | ReturnActionCommand, ReturnFormCommand, DisputeEditCommand, ReturnLineInput |
| Admin/report | CustomerDeletionCommand, ActivitySimulationCommand, AdminFilterQuery, CustomerReportQuery, RevenuePeriodQuery, ActivityTargetsQuery |
| Danh sách đọc | CatalogFilterQuery, OrderFilterQuery, CaseFilterQuery |

DTO nằm trong `miroir-controller/.../<context>/dto`, command/input lồng nhau trong
`miroir-application/.../<context>/command`, query trong `.../<context>/query`.

Audit hiện có **478 main Java files**, **42 request DTO**, **8 query classes** và
**45 command/nested input classes** (số này bao gồm checkout đã có). Không còn
`@RequestBody Map` hoặc `@RequestParam Map` trong controller, kể cả multipart và
file try-on. HTTP query/form dùng DTO factory đọc first-value từ servlet parameters
để không thay đổi xử lý tham số lặp, chuỗi trống và giá trị không hợp lệ.

## Luồng ví dụ

```text
POST /api/user-auth/login
  JSON {email,password}
    → LoginRequest.fromJson(...)
    → request.toCommand()
    → LoginUserUseCase.execute(LoginCommand)
    → IdentitySupport.login(command,"user")
    → command.email().value(), command.password().value()
    → LoginAccountUseCase / repository hiện có
```

Shop/customer identity vẫn lấy từ xác thực ở các endpoint đã xác thực; DTO không
thay đổi quyền truy cập hoặc các guard domain. Các use case trước đây đã nhận
primitive/model có kiểu tiếp tục dùng contract đó.

## Vì sao có InputField và compatibility adapter?

Các API cũ có nhiều hành vi không thể thay bằng binding String/Double mặc định mà
không đổi contract: field thiếu khác null, số dạng chuỗi khác JSON number, cờ bool
chỉ nhận literal true, invalid input phải trả message/status domain cũ, PATCH phải
giữ field chưa gửi. `InputField<T>` biểu diễn:

- `provided`: client có gửi field không;
- `value`: giá trị có kiểu dùng cho accessor;
- `original`: snapshot JSON bất biến của riêng field để adapter/policy cũ kiểm tra
  và chuẩn hóa đúng như trước, kể cả invalid shape.

Không lưu nguyên raw request Map trong DTO/command. Mỗi command khai báo field và
kiểu cụ thể; các object có schema như variant, measurements, bank settings, pickup
address, stylist profile đều có input record lồng nhau. Query/read-side được tách
khỏi command ghi.

`fromJson`/`fromLegacy` là factory chuyển đổi tại biên. Các policy/facade chưa cần
viết lại thuật toán chuẩn hóa nhận payload dựng từ named fields qua `legacyInput`.
Đây là bridge tương thích có chủ đích; không tuyên bố đã loại hết Map trong source.
Map còn dùng cho response/projection, snapshot document, attributes đã chuẩn hóa,
metadata provider và protocol payload. Helper địa chỉ/fit và các port nhận dữ liệu
đã chuẩn hóa không phải raw HTTP request mới.

PayOS giữ nguyên mọi field và JSON type của payload dùng xác minh chữ ký, kể cả
extension của provider. Try-on có slot file rõ ràng: modelImage/image/dressImage/
upperImage/lowerImage. Không gọi provider trả phí để kiểm thử đợt này.

## Kiểm thử và tính tương thích

- `mvnw.cmd -B clean verify`: **179 test**, không failure/error/skipped. Gồm 10 test
  compatibility mới và test reflection chặn controller nhận Map trực tiếp trở lại.
- Đối chiếu HTTP trước/sau: **205 tình huống khớp**, so status, message, JSON shape,
  số tiền và trạng thái nghiệp vụ; chỉ chuẩn hóa ID/time do server sinh như harness
  hiện có. Có thêm PATCH null/missing, malformed input, query lặp, profile, product,
  fit/stylist, chat, địa chỉ, admin và Billing ngoài các luồng checkout trước đó.
- Architecture: 478 source files, không vi phạm chiều phụ thuộc.
- Route annotations, sáu POM và resource/index definitions không đổi.
- Browser regression: **34 nhóm luồng**, 5 router checks và 4 DB invariants đạt;
  xem `work/typed-input-e2e-run.log`, `work/typed-input-e2e/summary.json`.
- Backend development HTTP 5003 / Socket.IO 5004 đã chạy bằng jar kiểm thử; frontend
  5174 vẫn chạy. Health/catalog read-only smoke đạt, checksum runtime khớp build.
  Workers/index initialization vẫn tắt. Dịch vụ test đã dừng, fixture được giữ.
  Tổng hợp tại `work/typed-input-progress.json`, `work/typed-input-live-smoke.json`.

Toàn bộ test ghi dữ liệu dùng MongoDB replica set localhost. HTTP parity tạo hai DB
clone riêng, rồi dọn đúng hai DB đó. Browser dùng provider giả lập; không xác nhận
availability của PiAPI/Gemini/PayOS thật.

## Bằng chứng

- Baseline jar/source/POM: `work/typed-input-baseline`.
- Test: `work/typed-input-final-verify.log`, `work/typed-input-test-summary.json`.
- API: `work/typed-input-parity/{summary,before,after}.json`.
- Audit toàn source: `work/typed-input-audit.json`; chạy lại `node tools/audit-typed-inputs.cjs`.
- Boundary: `work/typed-input-architecture.log`; chạy lại `tools/verify-architecture.ps1`.
- E2E: `work/typed-input-e2e-run.log`, `work/typed-input-e2e/*.json`.

Không đổi frontend, database/schema/index, dependency runtime, transaction, idempotency
hoặc quy tắc tồn kho/thanh toán. Baseline và báo cáo các vòng trước được giữ nguyên.
