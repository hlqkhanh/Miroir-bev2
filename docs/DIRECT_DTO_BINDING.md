# DTO được Jackson map trực tiếp

> Lượt tiếp theo đã đổi hợp đồng cập nhật: null giống thiếu trường, bỏ wrapper ở 172 property văn bản, frontend Java tách riêng. Xem [NULL_UPDATE_CONTRACT.md](NULL_UPDATE_CONTRACT.md); nội dung phân biệt missing/null bên dưới mô tả trạng thái trước thay đổi đó.

Ngày thực hiện: 04/12/2026. Baseline trước thay đổi: `work/direct-dto-baseline-20261204/` (source, POM và executable jar).

## Luồng hiện tại

```text
JSON
  → Jackson bind từng property vào request DTO
  → controller gọi DTO.toCommand() / toQuery()
  → new command/query với từng trường có tên
  → application / domain / repository như trước
```

Đã chuyển toàn bộ 42 DTO gốc và bổ sung DTO HTTP riêng cho các input lồng nhau; tổng cộng **55 DTO**. DTO không chứa command/query đã tạo sẵn. Không DTO nào còn `@JsonCreator(DELEGATING)`, `fromJson(Map)` hoặc gọi `Command.fromLegacy(Map)`.

Ví dụ `ProductEditRequest` thực tế có các property độc lập:

```java
public record ProductEditRequest(
    // Các property khác...
    HttpField<String> name,
    // Các property khác...
    HttpField<Double> price,
    HttpField<String> status,
    HttpField<List<VariantRequest>> variants
) {
    public ProductEditCommand toCommand() {
        return new ProductEditCommand(
            // Truyền từng property, không dựng request Map...
            name.toInput(),
            // ...
            price.toInput(),
            status.toInput(),
            variants.toInput(values -> values.stream()
                .map(VariantRequest::toCommand).toList()));
    }
}
```

Đoạn trên rút gọn danh sách tham số để minh họa; source khai báo và truyền đầy đủ các trường theo constructor. Controller vẫn nhận `@RequestBody ProductEditRequest`, rồi gọi `toCommand()` như trước. Command chỉ được tạo khi method này chạy, sau khi DTO đã được Jackson bind.

## Thiếu trường, null và đầu vào sai kiểu

`HttpField<T>` là kiểu property tại tầng HTTP, gồm:

- `provided`: JSON có chứa tên property hay không.
- `value`: giá trị được chuyển theo quy tắc API hiện tại.
- `original`: cây JSON bất biến của riêng property đó, để giữ null/kiểu dữ liệu khi validation hoặc xác minh chữ ký.

| JSON | provided | original |
| --- | --- | --- |
| `{}` | false | NullValue |
| `{"price": null}` | true | NullValue |
| `{"price": 250000}` | true | NumberValue |
| `{"price": "250000"}` | true | TextValue |

`HttpFieldDeserializer` là Jackson deserializer **cấp property**, được gắn bằng annotation trên kiểu `HttpField`. Jackson vẫn tự tìm và map từng property/nested DTO theo khai báo. Deserializer không đọc toàn request rồi tạo command.

`getAbsentValue()` trả `provided=false`; `getNullValue()` trả `provided=true` với JSON null. Giá trị `value` của null có thể là giá trị mặc định tương thích (ví dụ số 0), nên phải kiểm tra `provided` và `original` để nhận biết null; không chỉ nhìn `value == null`. Khi `toCommand()` chạy, ba thông tin này được chuyển sang `InputField<T>` của application.

Việc giữ JSON type cần thiết để không thay đổi lỗi/hành vi API cũ. Ví dụ Boolean dạng chuỗi vẫn không tự biến thành Boolean true; danh sách có phần tử sai kiểu tiếp tục đi đến validation như input rỗng, không bị âm thầm bỏ phần tử; service ID của hãng vận chuyển giữ nguyên số hay chuỗi.

## Nested DTO, query/form và provider

- Các kiểu `VariantRequest`, `MeasurementsRequest`, `BankTransferRequest`, `ContactRequest`, `PickupAddressRequest`, `CredentialsRequest`, `BudgetRequest`, `StyleProfileRequest`, địa chỉ và buy-now đều là model HTTP riêng. Mapper chuyển từng nested DTO sang nested application input.
- Checkout có DTO riêng cho recipient, buy-now item và shipping selection. `toCommand(authenticatedUserId)` tiếp tục lấy user ID từ xác thực; không tin userId trong body. Giữ name alias, presence của addressId/isDefault và ý nghĩa buyNowItems thiếu/null/rỗng.
- Query và multipart text field đi qua `RequestBinding.parameters()`: giữ phần tử đầu của repeated parameter, tạo JSON properties rồi để Jackson bind DTO. Không gom parameters thành raw body Map đưa cho command factory. File multipart tiếp tục dùng `MultipartFile`/upload adapter hiện tại.
- PayOS webhook dùng bean DTO có các field khai báo rõ ràng và `@JsonAnySetter` để giữ các extension provider đã ký. `data` là JSON mở, không ép bỏ trường lạ. Checkout vẫn dùng dictionary theo shop ID; đây là cấu trúc API hiện có.

Không thay các collection/schema/index MongoDB, POM/dependency, route hoặc response contract. Các `fromLegacy(Map)` trong application vẫn phục vụ reader snapshot/import hoặc nội bộ; không còn được DTO HTTP gọi. `Map` ở provider metadata, query DSL, persistence và response không thuộc phạm vi thay DTO này.

## Kiểm thử và bằng chứng

- `work/direct-dto-final-verify.log`: `mvnw.cmd -B clean verify`, **5.039 test**, 0 failure/error/skipped; có MongoDB transaction/integration test trên localhost.
- `DirectDtoBindingParityTest`: **4.469 test** đối chiếu 51 DTO/nested DTO với command reader trước đó, gồm 276 property qua missing/null/scalar/array/object/nested input; kiểm tra không có command/query nằm trong DTO, không có delegating creator; webhook giữ extension kể cả tên `extensions`.
- `DirectCheckoutBindingParityTest`: **166** ca đối chiếu checkout với oracle cố định từ DTO baseline, cộng các test checkout có sẵn về validation và authenticated identity.
- `work/direct-dto-audit.json`: 514 Java main files, 55 DTO, không delegating DTO, command wrapper, raw Map HTTP body/query, legacyInput bridge; không đổi route, resources hay POM.
- Architecture script chặn DTO gọi `fromLegacy` hoặc thêm `JsonCreator` để quay lại cách đọc whole-request Map.

Đối chiếu HTTP và E2E được ghi riêng tại `work/direct-dto-parity/` và `work/direct-dto-e2e/`. Provider ngoài trong E2E được giả lập; không phát sinh thanh toán/provider call thật và không chạy migration dữ liệu trên Atlas.

Kết quả: **205 tình huống HTTP** khớp baseline (giữ status/message/shape/amount/business state; chỉ chuẩn hóa ID/thời gian sinh động). E2E qua **34 nhóm**, thêm **5 kiểm tra router** và **4 bất biến dữ liệu** về tồn kho, trạng thái đơn và việc tính phí try-on một lần. Giao diện sử dụng production build hiện có, không đổi frontend source và không khởi động Vite dev server.

Jar cuối được thay vào runtime Java API **5003** / Socket.IO **5004**; health thành công, catalog HTTP 200 và SHA-256 runtime khớp artifact vừa verify. Worker và tự tạo index vẫn tắt. Các dịch vụ fake provider/backend test và container Mongo localhost đã dừng, giữ lại fixture. Xem `work/direct-dto-live-smoke.json`, `work/direct-dto-progress.json` và log E2E `work/direct-dto-e2e-run.log`.
