# Input thông thường: DTO → mapper → command

> Tài liệu của giai đoạn trước. Hiện 50 DTO trùng cấu trúc đã được bỏ để nhận command/query trực tiếp; chỉ giữ request/mapper cho checkout và webhook. Xem [thiết kế hiện tại và kiểm thử](DIRECT_COMMAND_INPUTS.md). Hợp đồng dữ liệu của giai đoạn này được giữ nguyên trong lần chuyển sang command trực tiếp.

Ngày kiểm tra: 05/12/2026. Báo cáo này thay thế mô tả input hiện tại trong các tài liệu của những vòng refactor trước.

## Luồng xử lý

```text
HTTP JSON/query/form
  → Jackson bind DTO với String/Double/Boolean/List/DTO con
  → controller gọi mapper của bounded context
  → command/query thuần Java
  → use case và validation nghiệp vụ
  → aggregate/repository/port
  → adapter MongoDB hoặc provider
```

Ví dụ cập nhật sản phẩm:

- `miroir-controller/.../catalog/dto/ProductEditRequest.java`: record chứa dữ liệu HTTP, không giữ command và không tự parse Map.
- `miroir-controller/.../catalog/mapper/CatalogRequestMapper.java`: `toCommand(ProductEditRequest)` chuyển từng thuộc tính, map `VariantRequest` sang `VariantInput`.
- `miroir-application/.../catalog/command/ProductEditCommand.java`: input ứng dụng với kiểu cụ thể, không phụ thuộc Jackson.
- `ProductInputNormalizer` và workflow sản phẩm tiếp tục kiểm tra giá, SKU, tồn kho và merge cập nhật với trạng thái đang lưu. Mapper không thực hiện quy tắc nghiệp vụ.

DTO không có `toCommand()`, `fromJson(Map)` hay annotation deserializer trên từng field. Mỗi context có một mapper để tránh tạo thêm một class mapper cho từng request đơn giản. Checkout lấy user ID từ principal đã xác thực khi map command, không tin user ID trong payload.

## Những phần đã bỏ

Đã xóa `HttpField`, `HttpFieldDeserializer`, `InputField`, `TextInputDeserializer` và `UpdateInputs`. Không còn tham chiếu các wrapper/deserializer này trong production source. Có 55 DTO và 10 mapper, qua kiểm tra kiến trúc trên 523 file Java.

`RequestBinding` chỉ xử lý transport: query/form nhiều giá trị lấy giá trị đầu tiên như trước, sau đó dùng Jackson tiêu chuẩn. Danh sách item nằm trong chuỗi JSON multipart được đọc thẳng thành DTO con. Không có bước chuyển toàn bộ command trở lại Map.

`SnapshotInputReaders` là chiều đọc document MongoDB cũ, dòng Excel và fixture kiểm thử sang dữ liệu có kiểu. HTTP mapper không gọi class này. Các Map còn lại là dictionary theo shop, metadata mở, read projection hoặc dữ liệu giao thức provider. Riêng `PaymentWebhookRequest.data` và unknown extension được giữ nguyên để xác minh chữ ký PayOS; không ép payload có chữ ký qua mô hình làm mất dữ liệu.

`Change<T>` trong model cập nhật nghiệp vụ vẫn được giữ: nó biểu diễn quyết định thay đổi trạng thái aggregate, không phải wrapper cho từng HTTP field.

## Quy ước dữ liệu

Với các thao tác cập nhật, thiếu trường hoặc `null` giữ nguyên giá trị đang lưu; chuỗi rỗng, danh sách rỗng, `0` và `false` là giá trị được gửi rõ ràng và vẫn qua validation nghiệp vụ. Không chuyển `null` thành `false`/`0` bằng primitive trong DTO. Xóa giá vốn/ảnh sản phẩm tiếp tục dùng các DELETE đã có, kèm kiểm tra quyền.

Input sai kiểu được Jackson xử lý theo kiểu khai báo. Ví dụ danh sách tag phải là JSON array; chuỗi CSV không còn được tự tách ở backend. Jackson vẫn có các chuyển đổi scalar tiêu chuẩn như chuỗi số sang Double, `"false"` sang Boolean, số sang String. Không có chính sách coercion tùy biến lặp lại trên từng field.

Các mặc định khi tạo mới cũng được thống nhất null như thiếu: quantity giỏ hàng null dùng mặc định 1; `buyNowItems: null` dùng giỏ hàng đã lưu; `addressId: null` dùng lựa chọn địa chỉ từ giỏ; retry checkout có cùng idempotency key trả đơn đã tạo. Danh sách buy-now rỗng và số lượng không hợp lệ vẫn bị từ chối. Đây là khác biệt so với một số nhánh kiểm tra presence của bản cũ, được nêu rõ trong đối chiếu HTTP bên dưới; không gọi chúng là kết quả tương thích tuyệt đối.

Unknown field của DTO được bỏ qua, kể cả thuộc tính contact không thuộc contract. Dữ liệu contact đã lưu vẫn được merge, không thay toàn bộ document bằng request.

## Frontend Java

Chỉ chỉnh `../miroir/frontend-java`; không chỉnh `../miroir/frontend`. `src/api/profilePayload.js` chuyển form preference CSV thành mảng String, số đo thành Number và bỏ số đo trống trước khi gửi. Vẫn giữ `false`/`0`; không sửa trực tiếp object của form. Các payload sản phẩm/admin/stylist hiện gửi số và mảng đúng kiểu.

## Kiểm thử đã chạy

| Kiểm tra | Kết quả |
| --- | --- |
| Maven `clean verify`, có Mongo replica set local | 1.862 test, 0 failure/error/skipped |
| Frontend unit + production build | 4 test qua, build thành công |
| HTTP so với jar trước refactor trên hai DB clone local | 205 tình huống: 186 giống, 19 khác biệt đã kiểm tra bằng assertion cụ thể |
| Browser E2E trên production frontend build | 42 nhóm qua, không có lỗi runtime/API ngoài tình huống cố ý gây lỗi lazy chunk |
| Điều hướng và phục hồi chunk | 5 kiểm tra qua |
| Kiểm tra dữ liệu sau E2E | 4 invariant về order/tồn kho/task billing qua |
| Audit source | Không đổi route, POM, resource/schema DB; không còn wrapper/deserializer bị loại bỏ |

1.862 test là bộ test hiện tại: ma trận ép kiểu JSON legacy được thay bằng ma trận DTO có kiểu, kiểm tra JSON sai cấu trúc và quy tắc null/missing. Không so trực tiếp số lượng này với 5.045 test của vòng trước. Các test transaction Mongo, Order/Cart/tồn kho/Billing, chữ ký PayOS với fixture Node SDK và chống sửa webhook vẫn được chạy; không skip test.

19 khác biệt HTTP gồm 11 phản hồi JSON sai kiểu trở thành lỗi bind 400, bỏ qua unknown contact field, các chuyển kiểu scalar tiêu chuẩn của Jackson và các mặc định null đã nêu trên. Chi tiết từng field/status/body nằm ở `work/plain-input-http/contract-differences.json`; `tools/check-plain-input-http.cjs` kiểm tra chính xác danh sách khác biệt, các response lỗi và giá trị tài chính của checkout, rồi tạo `reviewed-summary.json`. Những response còn lại được so toàn bộ sau khi chuẩn hóa UUID/ObjectId/mã đơn/thời gian sinh tự động.

E2E bao gồm đăng nhập/phân quyền, catalog/favorite/review, hồ sơ, địa chỉ, giỏ hàng, checkout, hủy/giao/đổi trả, chuyển khoản và xác nhận thanh toán, chat realtime, quản trị, CRUD sản phẩm/ảnh, null/missing/empty/zero và xóa giá vốn/ảnh. AI, try-on, upload và email dùng fake provider boundary trong bộ E2E; đây không phải lần xác nhận provider thật.

Log/report:

- `work/plain-input-final-verify.log`, `work/plain-input-test-summary.json`
- `work/plain-input-audit.json`
- `work/plain-input-http/`, `work/plain-input-http-run.log`, `work/plain-input-http-review.log`
- `work/plain-input-e2e/`, `work/plain-input-e2e-run.log`
- `../miroir/work/plain-input-frontend-unit.log`, `../miroir/work/plain-input-frontend-build.log`
- Screenshot và trace browser: `../miroir/work/performance/plain-input-e2e/`

Snapshot để đối chiếu nằm ở `work/plain-input-baseline-20261205/`. Test ghi dữ liệu trên Mongo localhost; không chạy các luồng ghi/payment/AI thật trên Atlas trong vòng refactor này.
