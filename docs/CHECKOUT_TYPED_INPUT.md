# Checkout: typed DTO and command

> Tài liệu lịch sử của lượt tách checkout. DTO checkout hiện đã chuyển sang Jackson bind từng property và nested DTO riêng; xem [Direct DTO binding](DIRECT_DTO_BINDING.md).

Luồng đầu vào hiện tại:

```text
POST /api/orders/checkout (JSON giữ nguyên)
  → CheckoutRequest (controller/commerce/dto)
  → IdentitySupport.authenticate(...)
  → request.toCommand(authenticatedUserId)
  → CheckoutCommand (application/commerce/command)
  → CheckoutUseCase.execute(command)
  → domain / repository / transaction hiện có
```

`CheckoutController.checkout` nhận `CheckoutRequest` thay cho `Map<String, Object>`.
`CheckoutUseCase` chỉ nhận một `CheckoutCommand`, lấy dữ liệu bằng accessor như
`command.idempotencyKey()`, `command.paymentFor(shopId)`, không đọc key của request body.
User ID của command luôn được lấy từ xác thực, không lấy từ JSON.

Command có các kiểu đặt tên rõ ràng cho `Recipient`, `BuyNowItem`, `Quantity` và
`ShippingSelection`. Map được giữ cho lựa chọn theo shop ID vì tập key thay đổi theo
giỏ: `Map<String, String>` và `Map<String, ShippingSelection>`. Command sao chép và
khóa collection đầu vào để không bị thay đổi từ bên ngoài.

## Tương thích

DTO có một JSON creator đọc Map ở đúng biên HTTP và chuyển một lần sang các field
có kiểu. Đây là parser tương thích, không lưu raw body Map trong DTO/command hoặc
truyền raw body vào use case. Cách này giữ coercion và lỗi API cũ; dùng binding DTO
mặc định có thể đổi lỗi domain thành `Invalid JSON request` hoặc làm mất khác biệt
giữa trường bị thiếu và trường được gửi `null`.

- `buyNowItems` thiếu: dùng giỏ đã lưu; null/empty/non-array: báo lỗi buy-now cũ.
- `addressId` thiếu: dùng địa chỉ từ giỏ; null/blank: không tự fallback.
- Recipient được gửi khác null: ưu tiên recipient và bỏ addressId; giữ alias name,
  note, cờ lưu địa chỉ/default, địa chỉ legacy/v2 và carrier area.
- Validation quantity/duplicate/missing variant vẫn chạy sau xác thực và kiểm tra
  idempotency key, trước tra cứu đơn cũ, với status/message hiện có.
- Phân biệt quantity JSON number `1.0` và string `"1.0"` như backend cũ.
- Payment không được gửi cho shop: cash; payment null được gửi rõ ràng: lỗi cũ.
- Carrier `service_id` vẫn là giá trị opaque của provider (có thể number/string);
  không ép thành string vì phép so sánh rate hiện tại phân biệt hai kiểu đó.
- Các helper `addressInput`, `buyNowLines`, `shippingFor` chỉ dựng payload cho
  address/cart/shipping resolver hiện có. Response/snapshot vẫn theo schema cũ.

Không đổi route, cấu trúc response, database/index, domain tính tiền, transaction,
idempotency, giữ tồn kho, tách đơn theo shop hoặc xử lý welcome offer.

## Kiểm thử

- `mvnw.cmd -B clean verify`: **169 test**, 0 failure/error/skipped. Bao gồm 7 test
  DTO/command mới và 13 integration test checkout với MongoDB replica set thật
  (rollback, idempotency, cạnh tranh tồn kho, vòng đời đơn).
- HTTP parity: **152 tình huống khớp** với jar trước refactor, gồm 32 tình huống
  bổ sung cho typed checkout; hai DB clone localhost được dọn sau đối chiếu.
- Browser regression: **34 nhóm luồng**, 5 router checks và 4 DB invariants đạt;
  xem `work/checkout-typed-e2e-run.log` và `work/checkout-typed-e2e/summary.json`.
- Architecture: kiểm tra 384 main Java source files, không có vi phạm.

Log: `work/checkout-typed-final-verify.log`, `work/checkout-typed-test-summary.json`,
`work/checkout-typed-parity/{summary,before,after}.json`,
`work/checkout-typed-architecture.log`. Baseline jar:
`work/checkout-typed-baseline/before.jar`.

Mọi test ghi dữ liệu dùng MongoDB localhost; browser test dùng provider giả lập.
Không thực hiện đơn mua hàng hoặc thanh toán thật trên Atlas/provider.

Backend development đã được cập nhật bằng jar kiểm thử tại HTTP 5003 / Socket.IO
5004; frontend 5174 vẫn chạy. Health/catalog read-only smoke đạt, checksum runtime
jar khớp build. Workers và index initialization vẫn tắt. Dịch vụ test đã dừng,
fixture localhost được giữ. Xem `work/checkout-typed-live-smoke.json` và
`work/checkout-typed-progress.json`.
