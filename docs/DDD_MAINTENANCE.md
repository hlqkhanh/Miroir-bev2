# Refactor workflow bảo trì sang DDD — 2026-12-03

Báo cáo vòng bảo trì này được giữ để đối chiếu lịch sử. Audit toàn backend và kết quả kiểm thử mới hơn xem [DDD_FULL_AUDIT.md](DDD_FULL_AUDIT.md).

Tiếp nối vòng aggregate ban đầu, thay đổi này chuyển các workflow bảo trì đã được nêu là còn dùng cơ chế cũ sang model có kiểu, repository/port và use case riêng. API, MongoDB, tên collection, BSON `_id`, resource/index definition, Maven dependency và lịch worker được giữ nguyên. Không thêm Redis, trường version/token mới hoặc bật worker trên dữ liệu thật để kiểm thử.

## Các phần đã chuyển đổi

| Workflow | Domain | Application | Infrastructure |
| --- | --- | --- | --- |
| Đóng tài khoản shop owner | `Account.requestDeletion`, `AccountClosure`, `ClosedShop`, `MediaAsset` | `DeleteShopOwnerAccountUseCase` | `AccountMaintenanceRepository` và `MongoAccountMaintenanceRepository` |
| Xóa customer | `AccountClosure` cho vai trò user | `DeleteCustomerAccountUseCase`; `FavoriteSupport` chỉ gọi use case | Cùng repository bảo trì tài khoản |
| Dọn media sau xóa owner | `MediaDeletionJob`: pending/processing, attempts, lease và lịch retry | `ProcessAccountMediaDeletionJobsUseCase` | `MediaDeletionRepository`, `MongoMediaDeletionRepository`: claim nguyên tử, scan retained references, ghi outcome theo lease |
| Seed admin | `Account.validateAdminProvisioning`, `Account.provisionAdmin` | `SeedAdminUserUseCase` dùng AccountRepository, SecurityPort và UnitOfWork | `MongoAccountRepository` patch đúng trường admin |
| Subscription legacy | `LegacySubscription`, `Migration` tính eligibility, cycle ID, startsAt và quota | `MigrateLegacySubscriptionUseCase`; `BillingSupport.legacy` là facade | `LegacySubscriptionRepository`, `MongoSubscriptionRepository` |
| Đối soát Billing | `RefundBillingSync`, model Billing đã có | `RunBillingWorkerUseCase`, `ReconcileRefundBillingUseCase` | `BillingMaintenancePort`, `MongoBillingMaintenanceAdapter` trả candidate có kiểu |
| Kết quả try-on định kỳ | `TryOnTaskOutcome` chỉ chứa trạng thái nghiệp vụ | `TryOnReconciliationPort`, `TryOnSupport.reconcile` | `TryOnTaskOutcomePort`, `MongoTryOnTaskOutcomeAdapter`; lỗi provider là metadata opaque |
| Quét đơn hết hạn và nhắc transfer | Order aggregate đã có; `TransferOverdueNotice` | `ExpireOrderUseCase`, `NotifyOverdueTransferUseCase`; `OrderSupport.expire` chỉ điều phối | `OrderMaintenancePort`, `MongoOrderMaintenanceAdapter` |
| Báo cáo strategy theo cycle | `StrategyReportSchedule` quyết định cycle cần xử lý | `RunStrategyReportsUseCase`; facade gọi cơ chế generate/report hiện có | `StrategyMaintenancePort`, `MongoStrategyMaintenanceAdapter` |

Use case bảo trì không giữ `Store` hoặc dựng biểu thức Mongo. Query candidate là read projection có kiểu qua port; quy tắc trạng thái thuộc domain. Query report, DTO/provider payload và lưu read projection tiếp tục được phép dùng cấu trúc linh hoạt. Những phần ứng dụng khác như API đổi mật khẩu/favorite hoặc metadata thanh toán không thuộc vòng bảo trì này, không được tuyên bố là đã loại bỏ mọi Store call.

## Luồng đóng shop owner

1. Chuẩn hóa email; domain kiểm tra password input và xác nhận `DELETE`; SecurityPort xác minh mật khẩu.
2. Trong cùng UnitOfWork, đọc Account và danh sách shop, lập kế hoạch `AccountClosure`.
3. Gom ảnh catalog theo publicId, tạo `MediaDeletionJob` pending; xóa catalog; thay shop bằng thông tin giữ lại có kiểu: id, slug `closed-{id}`, tên `Closed boutique`, trạng thái inactive và closedAt.
4. Adapter giữ `_id`, loại bỏ thuộc tính không nằm trong bản ghi shop giữ lại, dọn OTP/notification và xóa owner theo cách cũ. Lịch sử đơn, payment, return, conversation tiếp tục được giữ.
5. Chỉ sau commit mới disconnect socket shop. Lỗi ở bước đóng shop rollback cả xóa catalog và tạo job dọn ảnh.

Customer deletion tiếp tục giữ đúng phạm vi cleanup của code trước thay đổi: `users`, `addresses`, `carts`, `tryon_tasks`; không âm thầm mở rộng phạm vi xóa dữ liệu trong lần refactor này.

## Lease và retry của media job

```mermaid
stateDiagram-v2
    [*] --> pending
    pending --> processing: đến nextAttemptAt, claim nguyên tử
    processing --> processing: lease 5 phút hết hạn, claim mới và tăng attempts
    processing --> pending: còn reference, chờ 24 giờ
    processing --> pending: provider lỗi, chờ 1 giờ
    processing --> [*]: provider xóa thành công, xóa job theo lease đã claim
```

Mỗi claim so cả trạng thái và attempts cũ; các outcome so `id + status=processing + attempts + leaseUntil`. Worker của lease trước không thể xóa job hoặc chuyển job về pending sau khi worker khác đã claim. Không cần thêm token field vì dùng attempts/leaseUntil hiện có.

Trước khi gọi media provider, worker kiểm tra reference và quyền sở hữu lease. Đây là bảo vệ claim và ghi kết quả trong MongoDB; lời gọi provider không nằm trong Mongo transaction. Nếu provider xử lý quá thời hạn lease, cơ chế này không thể hủy lời gọi đang chạy. Không tuyên bố lease là bảo đảm tuyệt đối rằng hai lời gọi mạng không bao giờ chồng nhau.

## Migration và đối soát

- Chỉ plan `SHOP_OWNER_MONTHLY`, chưa có cycle, trạng thái active và chưa hết hạn mới được migrate. Giữ expiry cũ; startsAt lùi 30 ngày; quota là phần 60 lượt còn lại tính theo thời gian. Cycle ID giữ công thức cũ, có timestamp UTC đến millisecond.
- Use case đọc lại subscription trong transaction. Tạo cycle và patch subscription cùng commit; gọi đồng thời hoặc gọi lại không tạo thêm cycle hay ghi đè một plan đã đổi. Owner và subscription giữ unknown metadata.
- Account plan hiện hành có đường thoát nhanh trong facade; không mở transaction migration cho mỗi lần đọc gói Growth/Starter.
- Refund commission và marker `billingSyncedAt` nằm trong cùng transaction. Không đánh dấu đã sync nếu phần ghi ledger thất bại.
- Nhắc cycle hết hạn và invoice quá hạn giữ việc đổi trạng thái và tạo notification trong cùng transaction.
- Transfer quá hạn được đọc lại trạng thái rồi claim nguyên tử. Hai sweeper chỉ tạo một notification; nếu ghi notification lỗi thì rollback marker. Đơn đang chờ xác minh chuyển khoản tiếp tục không bị tự hủy.
- Kết quả try-on thất bại/rỗng chỉ ghi khi task còn chưa có completedAt, tránh một kết quả đến muộn ghi đè task đã hoàn tất.

## Kiểm thử và log

Vòng này đã chạy `mvnw.cmd -B clean verify`: **128 test, 0 failures, 0 errors, 0 skipped**. Các test Mongo dùng replica set local, tạo database UUID riêng rồi dọn database của test.

Thêm kiểm tra domain cho lease/retry, migration quota/expiry/cycle ID, account closure/admin provisioning, refund sync và eligibility của notice/report. Integration test bổ sung kiểm tra lease cũ, hai worker dọn ảnh đồng thời, seed admin giữ `_id`/createdAt/unknown field, migration đồng thời và rollback, notification chỉ một lần/rollback, refund reconciliation rollback, owner deletion rollback, customer retention và strategy worker tiếp tục sau một owner không tồn tại.

| Bằng chứng | File |
| --- | --- |
| Build sạch và kết quả JUnit/Mongo | `work/maintenance-final-verify.log`, `work/maintenance-test-summary.json` |
| Kiến trúc/formatter | `work/maintenance-architecture.log`; 310 main Java files; guard bổ sung cho 9 use case bảo trì không phụ thuộc Store |
| So API trước/sau vòng bảo trì | `work/maintenance-parity/summary.json`, `before.json`, `after.json`; **79 tình huống HTTP khớp** |
| E2E frontend với jar cuối | `work/maintenance-e2e/summary.json`, `routing-results.json`, các `*-results.json` và `work/maintenance-e2e-run.log`; **34 nhóm luồng, 5 kiểm tra router, 4 kiểm tra dữ liệu đều qua** |
| POM/resource/schema definition | `work/maintenance-change-manifest.json`: 6 POM và resource/index definition giữ nguyên |
| Runtime thật sau thay jar | `work/maintenance-live-smoke.json`: health/catalog thành công, SHA-256 runtime khớp jar đã kiểm thử; API 5003, Socket.IO 5004, frontend 5174 tiếp tục chạy |
| Baseline rollback | `work/maintenance-baseline-20261203/`: source, POM và before.jar trước vòng này |

Parity gồm 70 trường hợp đã có, đọc legacy subscription lần đầu/lần lặp, guard xóa owner, đóng owner, đọc đơn còn giữ lại, catalog đã xóa, xóa customer và token cũ bị từ chối. Mỗi server chạy trên một DB clone localhost, worker tắt. Không đóng tài khoản thật, không gọi task AI hay payment trả phí để chạy các test này.

Các kết quả E2E và runtime cuối cùng của vòng bảo trì được lưu trong `work/maintenance-progress.json` và các log/report có tiền tố `maintenance-`.

E2E dùng DB local và provider Gemini/PiAPI/media/mail giả lập. Smoke với cấu hình thật chỉ đọc health và catalog; giữ `WORKERS_ENABLED=false`, `MONGO_INITIALIZE_INDEXES=false`. Sau kiểm thử đã dừng server Java test 5001/5002, fake provider 5020 và container Mongo test; dữ liệu fixture được giữ để chạy lại. Chưa bật worker trên Atlas hoặc chuyển ingress production.
