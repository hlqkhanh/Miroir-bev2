# Audit và hoàn thiện DDD toàn backend Java — 2026-12-03

Đã rà source của cả năm module, phân loại domain/state, application command/query, mapper, HTTP và tích hợp. Những khoảng trống nghiệp vụ tìm thấy đã được refactor tiếp. Application hiện không gọi insert/update/delete của document Store; query facade chỉ nhận ReadStore. API route và resource/index definition giữ nguyên, không đổi MongoDB hoặc thêm dependency.

## Phạm vi audit

| Module | Main Java files | Vai trò |
| --- | ---: | --- |
| miroir-domain | 112 | Model/value/policy và repository contract có kiểu |
| miroir-application | 169 | Use case, command coordinator, query/DTO facade và outbound port |
| miroir-infrastructure | 51 | Mongo mapper/repository/projection và adapter bên ngoài |
| miroir-controller | 37 | HTTP/auth/multipart, không thay route |
| miroir-start | 13 | DI và cấu hình runtime |
| Tổng | **382** | Inventory từng file tại `work/full-ddd-audit.json` |

Audit kết hợp đọc các luồng ghi/quy tắc nghiệp vụ, kiểm tra source/dependency, kiểm tra model/repository và regression chạy thật. Script inventory không được coi là chứng minh mọi nhánh nghiệp vụ đều đúng.

## Những phần được refactor thêm

| Nhóm | Model/policy và thay đổi |
| --- | --- |
| PayOS checkout/gói/invoice | PaymentCheckout, PaymentCheckoutPolicy, PaymentCheckoutRepository và PaymentCheckoutCommands. Root quản lý pending/failed/cancelled/expired/paid, điều kiện poll/webhook và chặn lỗi đến muộn hạ trạng thái paid. Snapshot legacy và trường core được ghi trong cùng UnitOfWork. Quote vẫn dùng BillingPolicy để giữ cách tính cũ. |
| OTP/password reset | ResetChallenge, repository, PasswordResetCommands; request/verify/confirm có use case riêng. Domain giữ 6 chữ số, TTL/cooldown, giới hạn attempt, password minimum và single use. Failed attempt vẫn commit trước khi trả lỗi. Consume OTP và đổi password cùng transaction. |
| Sổ địa chỉ | PostalContact, CustomerAddress, AddressBook, repository và AddressCommands. Domain quyết định default, quyền sở hữu, guard địa chỉ đang chọn trong cart và default thay thế. Dataset/v2/legacy mapping tiếp tục qua LocationsPort. |
| Shipping configuration/phí | ShippingConfiguration với credential presence/merge, SaveShippingConfigurationUseCase và repository. Bật shipping cần pickup; masked token giữ token cũ; trường vắng mặt/null được giữ tại mapper. ShippingPrice giữ ngưỡng miễn phí **lớn hơn** 500.000đ. |
| Favorite | Favorites và ToggleFavoriteUseCase, repository dùng addToSet/pull. Domain chỉ cho thêm sản phẩm khả dụng, vẫn cho xóa favorite của sản phẩm đã ngừng bán. |
| Review | ProductReview, ReviewSummary và SubmitProductReviewUseCase. Rating, cách làm tròn, fit majority và 8 comment cuối thuộc domain. Review, summary và event cùng transaction. |
| Styling/fit | FashionPreferenceFeedback, RecordFashionFeedbackUseCase, FitObservation/FitFeedback và typed repository. FitRecommendationPolicy chứa thuật toán chọn size/consent, không đọc DB. Payload garment/profile vẫn là compatibility snapshot cho policy thuần Java. |
| Notification | Notification và ReadNotificationUseCase/repository, kiểm tra audience/member. DTO/list/read projection tách khỏi trạng thái readAt. Các workflow đã có UnitOfWork vẫn ghi notification trong transaction chung. |
| Admin | Account.changeOwnerStatus; PlanConfiguration/UpdatePlanConfigurationUseCase; CustomerBatchDeletion/DeleteCustomersUseCase. Batch cleanup rollback cùng việc xóa customer, giữ đơn/lịch sử và không chạm customer ngoài danh sách. |
| Catalog import/AI job | CatalogJob, CatalogJobRepository và CatalogJobCommands. Root quản lý trạng thái/counter/terminal job; diagnostics, workbook và output linh hoạt ở details port. Job import cũ không tự bị thêm timestamp vắng mặt. |
| Mở hội thoại/evidence | OpenConversationUseCase kiểm tra participant rồi upsert qua ConversationOpeningPort. OrderEvidencePort và PaymentCheckoutDetailsPort chỉ ghi evidence/provider metadata sau command nghiệp vụ. |
| Analytics/advice | AnalyticsProjectionPort chỉ append telemetry/cache advice/save report/remove demo events qua adapter. Không dùng nó để ghi account/order/payment. |

Order, Cart, Inventory, subscription/cycle/task/commission/ledger/invoice, ReturnRequest, Dispute, Product, Shop và workflow bảo trì từ các vòng trước tiếp tục dùng model/repository/use case có kiểu; test cũ được giữ lại và chạy lại.

## Ranh giới được siết lại

```mermaid
flowchart LR
    HTTP[Controller / API cũ] --> APP[Use case / compatibility facade]
    APP --> DOMAIN[Typed domain model và policy]
    APP --> REPO[Typed repository contract]
    APP --> QUERY[ReadStore / query projection]
    APP --> ACL[Evidence / provider / projection port]
    REPO --> MONGO[Mongo mapper và transaction]
    QUERY --> MONGO
    ACL --> ADAPTER[Infrastructure adapter]
```

- ReadStore chỉ có one/find/count/aggregate. Nó không có insert/update/delete/transaction; facade không thể ghi document qua cổng này.
- Store có khả năng ghi vẫn là contract phục vụ infrastructure và MongoUnitOfWork; không còn được giữ làm field/constructor dependency của facade application.
- Repository của domain nhận/trả model có kiểu, không nhận Map/BSON/Spring/ReadStore/Store. DddBoundaryTest bảo vệ các contract và state model mới.
- Domain không phụ thuộc application, Mongo, HTTP hoặc Spring. Application không tham chiếu infrastructure/controller/config, kể cả tên fully qualified.
- tools/verify-architecture.ps1 kiểm tra import/dependency và direct document write. tools/audit-ddd.cjs xuất inventory từng file, kiểm tra route annotations, sáu POM và resource definition so với baseline.

## Vì sao vẫn còn Map và Support

Không đổi API/schema đồng nghĩa phải giữ DTO, JSON từ provider, read projection, snapshot/mapping địa bàn, diagnostics và các thuộc tính mở rộng/legacy. Các details/evidence/projection port dùng Map ở ranh giới đó; mapper bảo vệ trường core do model sở hữu. Một số policy thuần Java cũ vẫn nhận/trả snapshot Map để giữ quy tắc và shape tương thích; chúng không giữ Map làm mutable aggregate state hay tự truy cập DB.

Support là facade đọc/chuyển DTO/điều phối tích hợp và gọi use case/policy. Việc còn tên Support hoặc Map trong những vùng này không tự tạo ra một khoảng trống DDD. Không tuyên bố đã loại bỏ mọi Map, thay mọi collection thành aggregate hoặc đưa mọi phép biến đổi JSON vào entity.

## Tương thích và kiểm soát đồng thời

- Không thêm collection, index definition, dependency, ORM _class hoặc migration dữ liệu thật. Giữ business ID, BSON _id, unknown metadata và snapshot cũ ở các mapper đã kiểm tra.
- POST/GET/PUT/PATCH/DELETE route annotations của toàn bộ controller giữ nguyên. Error/status/message/JSON shape được đối chiếu bằng executable trước/sau.
- Giá catalog có phần thập phân và cách checkout tính VND cũ tiếp tục được giữ; phí ship chỉ free khi merchandise total > 500000.
- Transaction retry cần ghi vào document chung để chống write skew. Request OTP, thao tác AddressBook và review dùng updatedAt có sẵn trên account/product làm điểm xung đột ghi; timestamp tăng ít nhất 1ms khi cần. Đây là thay đổi timestamp khi thao tác chạy, không phải thêm schema/version field hoặc backfill Atlas.
- Chỉ một confirm OTP thành công khi hai request dùng cùng code. Hai request default address giữ một default; hai review tạo summary nhất quán.
- Snapshot payment legacy và core fields rollback cùng nhau khi ghi snapshot lỗi. Provider failure đến muộn không đổi paid thành failed; không đổi điều kiện amount poll >= expected và webhook == expected của code cũ.
- Legacy subscription facade giữ accountType dùng trong request trong khi đọc lại dữ liệu sau migration, tránh làm mất điều kiện chọn gói.

## Kết quả kiểm thử cuối

| Kiểm tra | Kết quả | Bằng chứng |
| --- | --- | --- |
| Maven clean verify | **162 test, 0 failures, 0 errors, 0 skipped** | work/full-ddd-final-verify.log, full-ddd-test-summary.json |
| Domain/repository/query boundary | Qua; ReadStore không expose write/transaction; state model và repo mới có kiểu | DddBoundaryTest, work/full-ddd-architecture.log |
| Static audit | 382 main Java files; **0 application direct document write, 0 outer-layer reference** | work/full-ddd-audit.json |
| POM/resource/routes | 6 POM, resource/index definition và route annotations giữ nguyên | work/full-ddd-audit.json |
| HTTP trước/sau | **120 tình huống khớp** | work/full-ddd-parity/summary.json, before.json, after.json |
| Browser regression | **34 nhóm luồng qua**, 5 router checks, 4 DB invariants | work/full-ddd-e2e-run.log và work/full-ddd-e2e/*.json |
| Format | AOSP 4 spaces, dry-run không còn thay đổi | work/full-ddd-architecture.log |

Test bổ sung bao phủ single-use/cooldown/attempt/rollback của OTP, địa chỉ default đồng thời và cart guard, credential masking/presence, PayOS checkout reuse/invoice/underpayment/webhook/repeated activation/late failure, review đồng thời/rollback, preferences, notification/fit scope, job lifecycle/schema compatibility, admin batch deletion và snapshot legacy rollback. Các bộ test đã có cho core và bảo trì tiếp tục qua.

Parity chỉ chuẩn hóa thời gian và ID được sinh, gồm order code trong message notification; chữ ký JWT của token test được kiểm tra trước khi so claims. Nó so nguyên trạng status, message, cấu trúc JSON, số tiền và trạng thái nghiệp vụ. Test chạy trên hai DB clone localhost, worker tắt, test mailbox ghi file, provider key thật không được dùng. E2E sử dụng provider Gemini/PiAPI/media/mail giả lập; không xác nhận availability/chất lượng provider thật.

## Baseline, runtime và chạy lại

Baseline ngay trước vòng này: work/full-ddd-baseline-20261203 chứa src, POM và before.jar. Các baseline/báo cáo cũ vẫn được giữ. Không đổi ingress production hoặc bật worker trên Atlas để kiểm thử. Runtime smoke và checksum jar cuối nằm tại work/full-ddd-live-smoke.json; tiến độ/tổng hợp cuối tại work/full-ddd-progress.json.

```powershell
docker start miroir-ddd-tests-20261202
$env:MIROIR_TEST_MONGO_URI='mongodb://127.0.0.1:27029/?directConnection=true'
./mvnw.cmd -B clean verify
./tools/verify-architecture.ps1
node tools/audit-ddd.cjs
$env:MIROIR_PARITY_BASELINE='work/full-ddd-baseline-20261203/before.jar'
$env:MIROIR_PARITY_OUTPUT='work/full-ddd-parity'
node tools/ddd-http-parity.cjs
```

Browser harness tiếp tục ở miroir/scripts/frontend-routing-e2e.cjs, cần Java test profile 5001/5002, fake provider 5020 và production frontend build mà harness đang sử dụng. Không thay test URI localhost bằng Atlas.
