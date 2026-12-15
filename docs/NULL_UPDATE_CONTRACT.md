# Cập nhật thiếu/null và frontend Java riêng

> Tài liệu lịch sử của vòng 04/12. Vòng tiếp theo đã bỏ toàn bộ HttpField/InputField và chuyển sang DTO → mapper → command thông thường; xem [thiết kế và kiểm thử hiện tại](PLAIN_INPUTS.md). Quy ước thiếu/null giữ nguyên giá trị khi cập nhật vẫn được giữ.

Ngày thực hiện: 04/12/2026. Baseline source/jar: `work/null-update-baseline-20261204/`.

## Hợp đồng cập nhật

| Đầu vào | Hành vi |
| --- | --- |
| Không gửi / gửi null | Giữ nguyên trường tương ứng khi cập nhật |
| Gửi giá trị | Validate rồi cập nhật |
| Chuỗi rỗng | Xóa nội dung ở trường văn bản cho phép trống; trường bắt buộc vẫn được validate |
| Danh sách rỗng | Thay danh sách bằng danh sách rỗng |
| False / số 0 | Là giá trị rõ ràng, không bị coi là thiếu |

Cơ chế này áp dụng cho các DTO cập nhật Product/Variant, Profile/Measurements, Shop/Contact/BankTransfer, Address/Pickup/Credentials/ShippingConfiguration, Plan và Dispute. Checkout, webhook và các action nghiệp vụ là những hợp đồng riêng, vẫn giữ validation/ý nghĩa null theo protocol hiện tại. Những input tạo mới vẫn phải thỏa validation bắt buộc.

Đã đổi **172 property văn bản** từ `HttpField<String>` sang `String`, Jackson bind trực tiếp. `UpdateInputs.text()` ánh xạ null thành `InputField.absent("")`, chuỗi rỗng thành giá trị được gửi. Deserializer cấp property chỉ giữ các coercion văn bản đã có để tránh đổi validation ngoài phạm vi. Các DTO vẫn tạo command tại `toCommand()`/`toQuery()`, không dùng raw request Map hoặc chứa sẵn command.

`HttpField` được giữ cho những property cần JSON type/original wire value khi validate số, Boolean, nested object/list và protocol provider. `toUpdateInput()` coi JSON null như thiếu trường; `toInput()` dành cho protocol/action giữ ý nghĩa cũ. Mục tiêu là giảm wrapper ở nơi không cần, đồng thời giữ các quy tắc nhận input và chữ ký provider hiện có.

Các object/list không phải JSON Patch tổng quát: danh sách được thay thế khi gửi; block số đo vẫn là dữ liệu thay thế theo workflow trước đó khi được gửi với giá trị mới. Không gửi block hoặc gửi block null thì giữ nguyên. Shop contact được merge các key không null, giữ key không gửi; variant được ghép với dữ liệu hiện tại theo ID/SKU trước normalization, nên null/missing stock, active hoặc cost không làm mất dữ liệu hiện có. Variant mới vẫn cần dữ liệu bắt buộc.

Đã sửa các giá trị mặc định dễ gây ghi ngoài ý muốn: shipping thiếu/null is_active hoặc environment giữ trạng thái hiện tại; plan thiếu/null amount/name/features lấy cấu hình đang lưu thay vì trở về giá mặc định/0; profile null không thu hồi consent hoặc xóa preferences. False vẫn thu hồi consent theo nghiệp vụ.

## Xóa rõ ràng

```http
DELETE /api/shop-products/{id}/variants/{variantId}/cost-price
DELETE /api/shop-products/{id}/image
```

Hai route kiểm tra chủ shop, subscription và quyền sở hữu; use case `ClearProductFieldUseCase` ghi aggregate + thuộc tính trong cùng Mongo transaction. Variant không tồn tại trả lỗi và rollback cả thay đổi updatedAt. Giá vốn được đưa về null để giữ cách biểu diễn “chưa biết giá vốn” của database cũ; tồn kho không đổi. Xóa ảnh làm rỗng imageUrl/imagePublicId và đánh dấu embedding stale. Các route có thể gọi lại an toàn.

Xóa ảnh ở đây là xóa tham chiếu khỏi sản phẩm; không gọi Cloudinary delete trên asset có thể được dùng chung. Không phát sinh thao tác hủy asset/provider thật trong lượt triển khai này.

## Frontend độc lập

Source frontend gốc `miroir/frontend` không được chỉnh sửa. Đã copy source/config/assets sang `miroir/frontend-java`, đổi package thành `miroir-frontend-java` và cài dependencies riêng (node_modules không phải junction/symlink).

```powershell
cd D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir\frontend-java
npm run dev
```

Dev server dùng **127.0.0.1:5175**, API Java **localhost:5003/api**, Socket.IO **localhost:5004**. Bản sao có config riêng; khi deploy phải đặt URL ingress Java tương ứng. Không tự khởi động Vite trong lượt test; E2E dùng production build của bản sao với API proxy local.

Các API client PUT/PATCH loại null/undefined trong object JSON, giữ false/0/chuỗi rỗng/mảng rỗng; không sửa FormData. Màn hình sản phẩm không gửi costPrice:null để xóa: khi giá vốn cũ bị để trống, lưu sản phẩm xong sẽ gọi DELETE. Ảnh có nút “Xóa ảnh khi lưu”; xóa URL cũng dùng DELETE. Khi một request xóa sau bước lưu bị lỗi, UI báo trạng thái chưa hoàn tất để thử lại, thay vì báo thành công toàn bộ. Các request lưu/xóa không phải một transaction xuyên HTTP.

## Kiểm thử đã chạy

- `mvnw.cmd -B clean verify`: **5.045 test**, 0 failure, 0 error, 0 skipped. Có Mongo replica-set integration, test xóa giá vốn/ảnh, quyền sở hữu và rollback.
- DTO differential tests tiếp tục đối chiếu các giá trị khác null; expected adapter trong test biểu diễn rõ thay đổi presence/null mới. Thêm test riêng cho toàn bộ property null của sản phẩm, số 0, false, chuỗi/danh sách rỗng và nested variant null.
- **205 tình huống HTTP** trước/sau: **193 giữ nguyên**, **12 khác biệt chủ đích** do giữ profile/shop/address khi null và các response đọc lại dữ liệu đó. `tools/check-null-update-parity.cjs` assert cụ thể từng tên tình huống, đường dẫn field và giá trị cho phép; không bỏ qua mọi khác biệt. Harness parity cũ báo mismatch tại null vì nó yêu cầu khớp hợp đồng cũ; kết quả cuối là strict checker mới.
- Frontend `npm ci`, build production và **2 unit test** cho serializer cập nhật đều qua.
- **42 nhóm E2E**: 34 nhóm hồi quy hiện có + 8 nhóm kiểm tra null/empty/zero, giữ profile/plan/shipping, cập nhật variant và xóa giá vốn/ảnh qua UI. Thêm **5 kiểm tra router** và **4 bất biến dữ liệu** về tồn kho, đơn hàng và tính phí try-on một lần.
- Architecture audit **517 main Java files**, 55 DTO; không bridge legacyInput, raw Map HTTP input hoặc DTO bọc command. Hai DELETE mới là route bổ sung đã duyệt; các mapping cũ, POM/dependency và database resource/index không đổi.
- Runtime Java cuối trên **5003/5004**: health thành công, catalog HTTP 200, SHA-256 khớp jar vừa test. Worker và tự tạo index tắt.

Provider ngoài trong E2E được giả lập, MongoDB là local thật. Không gọi thanh toán/AI/provider trả phí thật hoặc migrate Atlas. Dịch vụ test/fake provider và container local đã dừng, giữ lại fixture; Java cấu hình thật được để chạy với worker/index off.

Log: `work/null-update-final-verify.log`, `work/null-update-test-summary.json`, `work/null-update-parity/summary.json`, `work/null-update-e2e/`, `work/null-update-e2e-run.log`, `work/null-update-audit.json`, `work/null-update-live-smoke.json`, `work/null-update-progress.json`. Log build/unit frontend ở `miroir/work/null-update-frontend-*.log`.
