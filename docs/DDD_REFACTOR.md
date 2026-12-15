# DDD refactor — 2026-12-03

Tài liệu này mô tả vòng refactor aggregate ban đầu. Các thay đổi và kết quả audit mới nhất nằm tại [DDD_FULL_AUDIT.md](DDD_FULL_AUDIT.md).

Backend tiếp tục chạy Java 21/Spring Boot, cùng API và MongoDB hiện có. Không thêm Redis, SQL, distributed lock, collection, version field hay dependency Maven để thực hiện refactor này.

## Cấu trúc và trách nhiệm

```text
miroir-domain/com/miroir/domain/
  commerce/model/       Order, Cart, OrderDraft, CartPricing, trạng thái và dòng hàng
  commerce/repository/ OrderRepository, CartRepository, CheckoutBatchRepository
  inventory/           InventoryItem, StockReservation, InventoryRepository
  billing/model/       BillingCycle, ShopSubscription, BillingInvoice,
                       TryOnBillingTask, CommissionAccount, BillingPlan, LedgerEntry
  billing/repository/  Contract có kiểu cho cycle, subscription, task, invoice, ledger
  catalog/model/       Product, ProductPrice
  catalog/repository/  ProductRepository
  identity/model/      Shop, bank settings, Account
  identity/repository/ ShopRepository, AccountRepository
  returns/model/       ReturnRequest, ReturnDraft, ReturnLine, Dispute
  returns/repository/  ReturnRepository, DisputeRepository
  conversation/model/ Conversation, ChatMessage, ChatParticipant
  conversation/repository/ ConversationRepository
  shared/              Money, DomainViolation
miroir-application/com/miroir/application/
  <context>/usecase/   Một thao tác nghiệp vụ trong mỗi file
  <context>/*Port      Query, phân quyền, snapshot và tích hợp bên ngoài
  <context>/*Support   Facade JSON cũ, query/read model và điều phối tích hợp
  shared/              UnitOfWork, DomainFailures
miroir-infrastructure/com/miroir/infrastructure/mongo/
  <context>/           Mapper BSON ↔ model và repository/port implementation
  MongoUnitOfWork      Dùng cùng ClientSession/transaction của MongoStore
miroir-controller/     URL, auth đầu vào, multipart và HTTP response cũ
miroir-start/          DI trong CommerceDomainConfig/RuntimeConfig/CatalogJobsConfig
```

Repository của domain nhận/trả model có kiểu, không nhận `Map`, BSON, Spring hay Store. Domain tự quyết định tính hợp lệ của thao tác; application điều phối nhiều aggregate; infrastructure thực hiện atomic update và ánh xạ schema cũ.

## Ví dụ: checkout

```mermaid
sequenceDiagram
  participant HTTP as CheckoutController
  participant UC as CheckoutUseCase
  participant UOW as MongoUnitOfWork
  participant Stock as InventoryRepository
  participant Order as PlaceOrderUseCase / Order
  participant DB as Mongo adapters
  HTTP->>UC: userId + request DTO cũ
  UC->>UOW: transaction
  UC->>DB: claim idempotency key; đọc giá/địa chỉ/shop phía server
  UC->>Stock: reserve(StockReservation)
  Stock->>DB: $elemMatch(stock >= qty, active) + $inc(-qty)
  UC->>Order: OrderDraft có Money và PricedOrderLine
  Order->>Order: kiểm tra payment method, lượng, giảm giá và tổng tiền
  Order->>DB: OrderCreationPort.insert(Order, snapshot)
  UC->>DB: cost snapshot; welcome offer; cart; checkout batch
  UOW->>DB: commit tất cả hoặc rollback tất cả
  UC-->>HTTP: response JSON cũ
```

`CheckoutUseCase` không thao tác collection hay viết biểu thức Mongo. Idempotency, trừ tồn, tạo đơn, redeem welcome offer và dọn giỏ nằm trong cùng transaction. Lỗi chèn đơn phải rollback tồn kho và batch claim. Mongo transaction cần replica set hoặc Atlas; test dùng replica set local.

## Những quy tắc đã đưa vào model/use case

| Context | Trách nhiệm domain và kiểm soát đồng thời |
| --- | --- |
| Order | Chuyển trạng thái, yêu cầu/duyệt hủy, báo chuyển khoản, xác nhận/từ chối thanh toán, hết hạn và hoàn tồn. Use case kiểm tra user/shop hiện tại; CAS trạng thái gốc tránh xử lý hai lần. |
| Cart | Quantity dương, cộng dồn không vượt tồn/overflow, đổi/xóa dòng, chọn địa chỉ, xóa giỏ. CartPricing giữ cách chọn một sản phẩm giảm welcome và cách làm tròn cũ. |
| Inventory | Atomic reserve theo product+variant+stock; restore trong cùng transaction của hủy/nhận hàng trả. Marker trên Order/Return bảo đảm hoàn tồn một lần. |
| Billing | Quota và delta ảnh try-on, snapshot giá/cycle tại đăng ký task, ledger hoa hồng và điều chỉnh âm sau hoàn tiền, phát hành/thu tiền/quá hạn invoice, lịch renewal, nhắc hạn và đóng cycle. |
| Product | Quyền sở hữu shop, giá catalog có phần thập phân, trạng thái publish/archive/trash, đánh dấu embedding cũ. Import Excel dùng cùng đường ghi Product; vector và metadata embedding đi qua port riêng. |
| Shop | Tên/slug/status, assignment owner cho admin, bank settings đầy đủ khi bật chuyển khoản, merge cập nhật từng trường. |
| Account | Đăng ký với độ dài mật khẩu theo vai trò, trạng thái pending của shop owner, kiểm tra trạng thái đăng nhập, complete/skip profile. Hash/JWT tiếp tục qua SecurityPort. |
| Returns | Delivered+paid, cửa sổ 7 ngày, giới hạn lượng và tiền hoàn, duyệt/từ chối/gửi trả/nhận/refund, khiếu nại sau từ chối hoặc 72 giờ. |
| Disputes | Điều kiện khiếu nại hoàn tiền, phân quyền thành viên/admin, phản hồi và resolution, chặn reply khi đã đóng. |
| Conversation | Thành viên hội thoại, nội dung/độ dài/ảnh/context của tin nhắn, preview, đọc tin, idempotency và tăng unread nguyên tử. Emit realtime sau commit. |

Với Returns và refund disputes, transaction chạm `orders.updatedAt` trên document đơn hiện hữu trước khi kiểm tra phần lượng/đơn tranh chấp còn khả dụng. Việc này tạo xung đột ghi để Mongo retry và đọc lại dữ liệu mới, tránh write skew khi hai transaction cùng tạo document con khác nhau. Không thêm field khóa hoặc đổi schema. Việc tạo yêu cầu vì vậy có thể cập nhật `updatedAt` của đơn.

## Giữ API và dữ liệu

- Controller giữ nguyên route, method, DTO và status code. `DomainFailures` dịch lỗi domain sang lỗi API tương thích.
- Mapper chỉ patch trường model sở hữu, giữ BSON `_id`, business ID, snapshot và thuộc tính không liên quan. Phân biệt trường vắng mặt với `null` tại các điểm tương thích.
- Giá Product vẫn hỗ trợ số thập phân. Checkout tiếp tục dùng giá VND nguyên và cách tính của bản cũ; không tự thay cách thu tiền khi refactor.
- Không thay payment plan đã gán, checkout PayOS đang chờ, cấu hình provider, `.env`, Mongo index hoặc dữ liệu Atlas để chạy regression.
- Snapshot/response lịch sử của một số command vẫn giữ cách trả dữ liệu của backend cũ, dù DB đã append event mới. Không âm thầm đổi response trong refactor kiến trúc.

## Phạm vi còn dùng cơ chế cũ

DDD không yêu cầu mỗi collection trở thành aggregate. Report, catalog read projection, AI/provider payload, shipping DTO và metadata media tiếp tục là cấu trúc linh hoạt. Workflow bảo trì đã được chuyển tiếp ở vòng [DDD_MAINTENANCE.md](DDD_MAINTENANCE.md); các lệnh còn lại được xử lý trong [DDD_FULL_AUDIT.md](DDD_FULL_AUDIT.md). Query facade hiện dùng ReadStore không có insert/update/delete/transaction. `*Support` giữ vai trò tương thích, chuẩn hóa DTO, đọc projection và gọi domain/use case/port; không bị đổi tên hàng loạt để tạo cảm giác đã chuyển kiến trúc.

Các domain policy cũ vẫn được giữ để bảo toàn validation/normalization và làm đối chiếu. Các business root mới không chứa `Map<String,Object>` làm trạng thái. `DddBoundaryTest` và `tools/verify-architecture.ps1` kiểm tra hai ranh giới này.

## Rollback và triển khai

Baseline trước thay đổi được giữ tại `work/ddd-baseline-20261203`, gồm source, POM và `before.jar`. Bộ parity so baseline với jar mới trên hai DB local tách biệt rồi dọn đúng DB của test. Không chạy hai backend có worker ghi trên cùng DB. Khi chạy launcher live-check để kiểm tra bản mới, giữ workers và tự khởi tạo index tắt như cấu hình đã dùng trước đó.
