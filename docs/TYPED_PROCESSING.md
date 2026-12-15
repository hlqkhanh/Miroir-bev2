# Typed processing sau khi bỏ legacyInput

> Cập nhật tiếp theo: DTO đã được tách khỏi command và Jackson bind trực tiếp từng property. Phần mô tả request DTO đọc Map trong tài liệu này là trạng thái lịch sử; xem [Direct DTO binding](DIRECT_DTO_BINDING.md) cho code hiện tại.

Ngày kiểm tra: 04/12/2026. Phạm vi: các bridge tái dựng request từ command/query bằng `legacyInput()` và `legacyFiles()`. Baseline là source và jar trước lượt thay đổi này, lưu tại `work/typed-processing-baseline-20261204/`.

## Thay đổi thực tế

Đã xóa 50 phương thức `legacyInput()` và mọi nơi gọi chúng. `InputField.write(Map, key)` cùng các helper dựng lại địa chỉ, shipping selection và upload Map từ command cũng đã được bỏ. Không chỉ đổi tên hoặc bọc Map bằng một record.

Luồng hiện tại:

```text
JSON / query / multipart
  → request DTO đọc tại HTTP boundary
  → command/query với từng trường có tên
  → validation/normalization đọc trực tiếp các trường có kiểu
  → model thay đổi / value object / aggregate có kiểu
  → port có kiểu
  → infrastructure mã hóa document hoặc payload provider
```

Ví dụ cập nhật sản phẩm:

```text
ProductEditRequest.toCommand()
  → ProductSupport.save(ownerId, productId, ProductEditCommand)
  → ProductInputNormalizer.normalize(command, partial, admin)
  → ProductChanges + Product.Edit
  → SaveProductUseCase.execute(..., ProductChanges)
  → ProductRepository.save(Product)
    + ProductDetailsPort.applyChanges(id, ProductChanges)
  → MongoProductRepository
  → ProductChangesMapper.document(changes)
  → MongoDB trong cùng UnitOfWork transaction
```

Normalizer không tạo `Map body` hoặc `Map patch` để chạy lại policy cũ. Nó trả `ProductChanges` với `Change<String>`, `Change<Double>`, danh sách `Variant` và `Measurements` có kiểu. `Change.specified` phân biệt bỏ qua trường với chủ động gán `null`. Ví dụ không gửi `costPrice` sẽ giữ giá vốn cũ; gửi `costPrice: null` vẫn xóa giá vốn như hợp đồng trước đó.

## Các nhóm xử lý

| Luồng | Kiểu được dùng trong xử lý |
| --- | --- |
| Catalog owner/admin | `ProductEditCommand` → `ProductInputNormalizer` → `ProductChanges`, `Product.Edit` |
| Profile | `ProfileCommand` → `ProfileChanges`, `Measurements` → `AccountProfilePort.applyChanges` |
| Shop | `ShopEditCommand` → `ShopAttributes`, `Shop.Edit`, dữ liệu ngân hàng có kiểu |
| Địa chỉ | `AddressEditCommand` → `LocationSelection` → `ResolvedLocation`, `NormalizedAddress` |
| Cấu hình giao hàng | `ShippingConfigurationCommand` → `ShippingMetadata`, pickup/location và credentials có kiểu |
| Báo phí/checkout | `CarrierRateQuery`, `CheckoutCommand.ShippingSelection`, `CartLine`, địa chỉ có kiểu |
| Return/dispute | `ReturnLineInput`, `ReturnFormCommand`, `ReturnActionCommand`, `DisputeEditCommand`; đọc getter trực tiếp |
| Chat/cart/login và các action | Đọc trực tiếp command; không chuyển toàn command thành Map trong facade/use case |
| PayOS webhook | `PaymentWebhookCommand` → adapter xác minh chữ ký → `VerifiedPayment` → application xử lý orderCode/amount/code có kiểu |
| Sửa plan | Getter của `PlanEditCommand` → `PlanConfiguration` |
| Fit | `FitRecommendationCommand` → `FitModels.Profile/Product/Variant` → thuật toán trả `Recommendation` có kiểu |
| Outfit/RAG | `OutfitRecommendationCommand` → `OutfitRequest` → retrieval/budget có kiểu; `OutfitGenerationInput` được encoder của provider mã hóa |
| Feedback/telemetry | `FashionFeedbackMetadata`, `ShopEventProjection`; giữ phần metadata JSON mở theo hợp đồng cũ |
| Query danh sách/report | Getter của query record → điều kiện tìm kiếm; không dựng lại Map chứa toàn bộ query request |

## Vì sao vẫn thấy Map và fromLegacy

`fromLegacy(Map)` là reader **một chiều** tại ranh giới JSON, form hoặc snapshot lưu trước đây. Ví dụ `ProductEditRequest` đọc JSON rồi gọi `ProductEditCommand.fromLegacy(input)` một lần. Sau đó `ProductSupport` dùng `command.price()`, `command.variants()`, không gọi một hàm để dựng lại request Map. Reader này chưa được đổi tên để tránh lẫn thay đổi tên với thay đổi hành vi.

`InputField<T>` giữ presence và cây `WireValue` bất biến để bảo toàn khác biệt giữa thiếu trường, `null`, chuỗi số, số và kiểu sai. Validation hiện tại phải tiếp tục trả đúng lỗi nghiệp vụ trước đây, thay vì tự động biến mọi đầu vào sai thành lỗi binding của Spring. Cây wire chỉ dùng cho kiểm tra kiểu/coercion đã được chỉ rõ, JSON mở, chữ ký và encoding; không có helper xuất toàn command thành Map.

Những Map còn lại có phạm vi cụ thể:

- `ReadStore`, snapshot MongoDB và read projection/response: chưa chuyển toàn bộ read model sang class. Đây không phải đầu vào command được tái dựng.
- Query DSL và aggregation MongoDB: biểu diễn `$and`, `$set`, pipeline và filter.
- Adapter database/provider: `ProductChangesMapper`, `LocationDocuments`, `OutfitPromptEncoder`, webhook PayOS encoding. Chỉ ranh giới này mã hóa dữ liệu có kiểu thành document/protocol.
- Metadata có schema mở, extension của webhook, dữ liệu tham chiếu của AI và JSON response. Không thể bỏ trường lạ mà vẫn giữ nguyên hợp đồng API/chữ ký và dữ liệu cũ.
- Pipeline import workbook, các patch bảo trì/return được tạo nội bộ và các policy xử lý snapshot cũ vẫn có document Map. Ví dụ overload `SaveProductUseCase.execute(..., Map attributes)` phục vụ `ProductImportSupport`; luồng HTTP sửa sản phẩm dùng overload `ProductChanges`. Đây không phải tuyên bố toàn backend không còn Map.

## Kiểm chứng

- `mvnw.cmd -B clean verify`: **404 test, 0 failure, 0 error, 0 skipped**, có Mongo integration test trên replica set localhost.
- Trong đó **196** ca đối chiếu normalizer sản phẩm với policy trước refactor (owner/admin, tạo/cập nhật, hợp lệ/sai kiểu/null/presence); **28** ca đối chiếu thuật toán fit với oracle cố định từ baseline (đo thực/ước lượng/override/consent).
- **205 tình huống HTTP** so sánh với jar baseline: giữ status, message, cấu trúc response, số tiền và trạng thái nghiệp vụ; chỉ chuẩn hóa ID/thời gian sinh động.
- E2E production frontend: **34 nhóm** qua; thêm **5 kiểm tra router** và **4 bất biến dữ liệu** về tồn kho/thanh toán/try-on.
- Source audit **498 Java main files**, không bridge legacyInput/legacyFiles, không raw Map HTTP input; không đổi mapping route, module POM và resource cấu hình/index so với baseline.
- `verify-architecture.ps1` chặn tái đưa bridge vào source và tiếp tục kiểm tra chiều dependency; JUnit guard kiểm tra các model chuẩn hóa có state có kiểu.

Log và báo cáo: `work/typed-processing-final-verify.log`, `work/typed-processing-test-summary.json`, `work/typed-processing-parity-final/summary.json`, `work/typed-processing-e2e/`, `work/typed-processing-audit.json`.

Bản jar cuối cũng đã khởi động thành công trên API 5003/Socket.IO 5004; health thành công và catalog trả HTTP 200, SHA-256 runtime khớp jar vừa verify. Worker và tự tạo index được tắt. Các dịch vụ giả lập và container Mongo test đã dừng, dữ liệu fixture được giữ lại. Xem `work/typed-processing-live-smoke.json` và `work/typed-processing-progress.json`.

E2E dùng MongoDB thật trong môi trường local, provider ngoài được giả lập. Test chữ ký PayOS dùng fixture tương thích Node SDK và kiểm tra sửa payload bị từ chối. Lượt refactor này không phát sinh thanh toán thật, không gọi lại Gemini/PiAPI thật và không chứng nhận khả dụng Atlas Vector Search ngoài môi trường test. Không thay database/schema production, không chạy migration dữ liệu trên Atlas.
