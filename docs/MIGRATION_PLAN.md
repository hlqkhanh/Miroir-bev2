# Kế hoạch chuyển backend Miroir sang Java Spring Boot

Ngày lập: 02/12/2026, múi giờ Asia/Ho_Chi_Minh. Trạng thái: kế hoạch triển khai; chưa chuyển backend hoặc dữ liệu production.

Mục tiêu là thay implementation Node.js bằng Java Spring Boot tại `D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir-java`, giữ API, dữ liệu MongoDB, workflow nghiệp vụ, frontend web/mobile và tích hợp hiện có. Chia dự án thành năm Maven module theo cấu trúc source bán vé đã thống nhất. Mỗi giai đoạn chỉ được đánh dấu hoàn thành khi có bằng chứng kiểm thử cho tiêu chí của giai đoạn đó.

Không thể chứng minh mọi tình huống bằng một lần test. Điều kiện đưa Java vào sử dụng là không còn sai khác ngoài danh sách đã quyết định rõ, tất cả bất biến quan trọng vượt qua test và diễn tập rollback thành công. Một chức năng chưa kiểm thử không được ghi là đã bảo đảm tương thích.

## 1 Phạm vi và các quyết định đã chốt

| Nội dung | Quyết định |
|---|---|
| Source đối chiếu | `D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir/backend` cùng frontend và mobile hiện tại |
| Source đích | `D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir-java` |
| Kiến trúc | Một ứng dụng triển khai chung; năm Maven module theo tầng |
| Database chính thức | MongoDB hiện tại, giữ collection, field, ID, document shape và lịch sử |
| RAG | Giữ Atlas Vector Search, collection/index, embedding và provider hiện tại |
| API | Giữ method/path, input, status, JSON, lỗi, phân trang, multipart và phân quyền |
| Realtime | Giữ giao thức Socket.IO đang dùng bởi web/mobile, namespace, room và payload |
| Ngoài phạm vi | PostgreSQL, chia microservice, thêm Kafka/Redis/cache mới, đổi frontend, đổi model AI hoặc luật giá |
| Môi trường test ghi | Database local/staging riêng với dữ liệu giả hoặc bản sao được bảo vệ |
| Chuyển đổi | Node ngừng nhận ghi và ngừng worker trước khi Java trở thành bên ghi chính |

Java 21 là baseline dự kiến. Chọn và khóa một Spring Boot release còn được hỗ trợ, cùng BOM, Maven Wrapper, Mongo driver và dependency sau PoC tương thích ở giai đoạn 1. Không sao chép mặc định Java 23/Spring Boot 3.3.5 từ source mẫu. Không đổi phiên bản giữa các giai đoạn nếu chưa chạy lại kiểm tra liên quan.

Không sửa source Node trong lúc migrate ngoài những thay đổi vận hành cần thiết được ghi riêng. Không bỏ chức năng cũ chỉ vì nó ít được sử dụng. Chức năng development-only giữ điều kiện môi trường tương ứng.

## 2 Baseline và danh mục cần bao phủ

Manifest hiện tại có 183 entry `use-cases`, 6 helper và 3 mapper. Snapshot HTTP hiện có ghi 164 tổ hợp method/path; đây là snapshot lồng router, chưa thay thế việc xuất lại route runtime ở giai đoạn 0. Source có 21 controller và 25 router theo HTTP manifest.

| Nghiệp vụ | Use case theo manifest | Các chức năng cần đối chiếu |
|---|---:|---|
| identity | 35 | User, owner, admin, shop, profile, favorite, mật khẩu, xóa tài khoản |
| catalog | 21 | Catalog, sản phẩm, biến thể, import, archive, review, sales |
| commerce | 19 | Giỏ, mua ngay, checkout, đơn, thanh toán thủ công, hủy và hết hạn |
| returns | 18 | Trả từng phần, shipment, refund, dispute, admin xử lý |
| shipping | 11 | Địa chỉ v2/legacy, carrier mapping/config, phí và vận đơn |
| billing | 23 | Subscription, trial policy, payment, cycle, quota, overage, credit, commission |
| styling | 16 | Fit, stylist, retrieval, embedding, try-on, feedback, fallback |
| conversation | 6 | Hội thoại, tin nhắn, actor, read/unread, quyền truy cập |
| notification | 3 | Tạo/lấy/đọc thông báo |
| reporting | 31 | Customer/admin/shop analytics, doanh thu, insights, advice và strategy |

Media adapter, middleware, Socket.IO, worker, script và diagnostics phải có checklist riêng; số lượng use case không phải toàn bộ phạm vi. Các interface Java mới có thể gộp/tách khác tên hàm cũ nhưng mỗi entry nguồn phải có đích hoặc lý do xử lý được ghi lại.

Kết quả tham chiếu gần nhất trong `miroir/outputs/miroir-e2e/report.json`: 160 test backend và 29 nhóm E2E qua, frontend build qua. E2E đó giả lập biên AI/upload/email; chưa xác minh live payment, chất lượng AI, live Atlas vector search hoặc app mobile native. Chạy lại baseline khi bắt đầu thực thi và lưu commit/tree hash cùng log mới. Các test chỉ kiểm tra cấu trúc JavaScript cần được thay bằng mục tiêu kiểm tra kiến trúc Java, không yêu cầu số test Java phải bằng 160.

Các file kèm kế hoạch: `source-baseline.json`, `http-inventory.json`, `use-case-tracker.csv`. Không chứa URI, token, mật khẩu hoặc nội dung `.env`. Inventory tạo tự động chỉ là điểm xuất phát; route middleware và response contract cần được đặc tả thêm.

## 3 Cấu trúc và chiều phụ thuộc Maven

```text
miroir-java/
  pom.xml
  miroir-start/
  miroir-controller/
  miroir-application/
  miroir-domain/
  miroir-infrastructure/
  docs/
```

| Maven module | Nội dung và dependency được phép |
|---|---|
| miroir-domain | Model, policy, value object, repository interface của domain, exception nghiệp vụ; không Spring, HTTP, Mongo, SDK |
| miroir-application | Use case, command/result, port cho dịch vụ ngoài, điều phối transaction qua abstraction; phụ thuộc domain |
| miroir-infrastructure | Mongo document/mapper, repository adapter, transaction adapter, HTTP/SDK client, Socket.IO transport; phụ thuộc application và domain |
| miroir-controller | REST controller, request/response DTO, HTTP mapper, exception advice; phụ thuộc application và kiểu domain cần thiết |
| miroir-start | Main, configuration, DI, lifecycle, security wiring, scheduler và runnable jar; ghép các module còn lại |

Trong mỗi tầng chia package `identity`, `catalog`, `commerce`, `returns`, `shipping`, `billing`, `styling`, `conversation`, `notification`, `reporting`, `media`. Không tạo Maven module thứ sáu để chứa toàn bộ common; phần chung thuần nghiệp vụ ở domain, abstraction chung ở application, implementation chung ở infrastructure.

Mỗi use case có file riêng. Tách HTTP DTO khỏi document và domain khi chúng có vòng đời/shape khác nhau. Repository interface cho aggregate ở domain; port cho AI/media/email/retrieval và transaction ở application. Application không import implementation infrastructure. Scheduler là adapter gọi use case, không chứa thêm bản sao workflow. Controller không import MongoTemplate hoặc SDK.

Không để parent POM khai báo starter-web/Mongo cho tất cả module. Parent quản lý dependency/version; từng module khai báo dependency thực sự cần. Chỉ start được đóng gói executable Spring Boot jar; các module còn lại là library jar.

ArchUnit và Maven Enforcer kiểm tra chiều phụ thuộc, package nghiệp vụ và dependency vòng. Không coi interface ở domain là lý do để đặt annotation Mongo/JPA lên domain model.

## 4 Những tương thích phải khóa trước khi viết Java

### 4.1 HTTP và bảo mật

- Giữ method/path và alias đang được frontend/mobile gọi, gồm cả các route giỏ hàng dưới users và orders. Xuất đầy đủ router lồng và middleware runtime; phân biệt route mount với endpoint.
- Ghi rõ query default, giới hạn page/limit, sort/tie-breaker, cursor, array order, response wrapper và thông điệp lỗi quan sát được. So sánh JSON theo ngữ nghĩa, không yêu cầu thứ tự key.
- Phân biệt thiếu field, null, chuỗi rỗng, false và số 0. Kiểm tra coercion từ query/form: Java strict parsing không được vô tình đổi hành vi API.
- JWT: giữ secret theo từng role, thuật toán đã dùng, encoding, claim, expiry và actor. User có `role=user`; owner hiện dùng `ownerId/email`, không tự yêu cầu role claim chưa tồn tại; admin có `adminId/role=admin`. Kiểm thử token cũ trên Java và token Java trên Node cho rollback.
- Giữ bcrypt hash hiện có; kiểm tra prefix, Unicode, mật khẩu dài và byte encoding theo bcryptjs. Không rehash hàng loạt; chỉ rehash sau đăng nhập nếu có quyết định và tương thích rollback.
- Spring Security phải giữ 401/403/404, optional-auth route, stateless bearer flow, CORS/OPTIONS và owner/shop ownership. Không bật CSRF hoặc redirect form-login làm hỏng API hiện hành.
- Giữ OTP SHA-256, account type, TTL, cooldown, số lần thử, one-time use, chống lộ email. Password reset đang dùng `password_reset_otps`.
- Upload giữ tên part, MIME, số file, boundary, UTF-8 filename và giới hạn: ảnh tối đa 10 MiB/file; chat và order attachments tối đa 3 ảnh theo middleware tương ứng; Excel 20 MiB/part `file`. Chốt request aggregate limit phù hợp số part; không áp giới hạn tổng 10 MiB làm hỏng request nhiều ảnh.

### 4.2 MongoDB và transaction

- Lập bảng mapping từng collection/field bằng document mẫu đã ẩn dữ liệu nhạy cảm; kiểm tra cả collection tạo động qua biến, không chỉ chuỗi literal trong source.
- Giữ `_id` và business `id` riêng biệt. Không annotate business id sai khiến document cũ không tìm thấy. Giữ cả nested IDs, array order, date BSON, numeric BSON type và absent/null semantics.
- Không tự thêm `_class`, đổi tên field, overwrite document bằng `save()` hoặc biến field chưa biết thành mất dữ liệu. Ưu tiên targeted update, explicit converters và round-trip test.
- Giá/tiền VND dùng phép tính chính xác và kiểm tra miền giá trị; so sánh kết quả rounding/partial discount với Node. Java BigDecimal không tự đồng nghĩa document cũ được ghi đúng kiểu BSON.
- Tắt auto-index/schema alteration khi khởi động production. Lập manifest index gồm unique, partial, TTL, compound, collation và Atlas search. Index cũ nào code Node từng drop phải được xử lý bằng bước kiểm soát, không tự lặp trong startup Java.
- Mongo transaction cần replica set/sharded deployment phù hợp; local test cũng phải là replica set. Cấu hình transaction manager/adapter và read/write concern tương đương.
- Tất cả read/write cần nằm trong transaction phải dùng cùng session. Native collection call không tự thừa hưởng session như MongoTemplate; có test xác minh.
- ADR transaction chọn một cách nhất quán: MongoTemplate + MongoTransactionManager/TransactionTemplate, hoặc Java driver callback transaction qua UnitOfWork port. Kiểm chứng transient transaction retry và unknown commit retry; không mặc định `@Transactional` có cùng retry semantics với Node `withTransaction`.
- Không chạy song song các thao tác trên cùng transaction session. Không nuốt exception khiến transaction commit dữ liệu dang dở. Với checked exception phải định nghĩa rollback rõ ràng.
- Atomic stock decrement, checkout unique claim, inventoryRestockedAt, welcome-offer claim và billing settlement phải giữ predicates; không đổi thành read rồi save toàn bộ document.

### 4.3 Các khác biệt dễ làm sai kết quả

- RegExp tìm kiếm, case-insensitive email/SKU, timezone Asia/Ho_Chi_Minh và UTC, ranh giới ngày/tháng, anchor day billing, DST nếu dữ liệu ngoài Việt Nam.
- JSON của Java phải tránh recursion, enum đổi chữ, Instant serialization khác và BigDecimal trả thành chuỗi ngoài contract.
- HTTP error của provider, timeout/retry/backoff phải được map theo hành vi hiện tại; không retry mọi POST một cách mù quáng.
- Không shadow hoặc replay request ghi/webhook lên hai backend cùng DB để so sánh.

## 5 Giai đoạn 0 Đóng băng baseline và chuẩn bị đối chiếu

1. Ghi git commit và fingerprint file hiện tại, gồm working-tree chưa commit; quản lý thay đổi Node phát sinh trong thời gian migration bằng change log và rebaseline.
2. Xuất lại HTTP inventory, use-case map, socket event contract, job schedule, provider operations, env/config key và script vận hành. Kiểm kê consumer web và mobile.
3. Với từng API, ghi actor, request schema, response schema, lỗi, mutation, collection, side effect và test case. Chốt goldens cho edge case, không chỉ happy path.
4. Tạo fixture chung: customer/owner/admin, nhiều shop, active/expired/suspended plan, product variants, địa chỉ legacy/v2, orders từng trạng thái, returns, chat và quota.
5. Chạy Node baseline unit/integration/E2E, lưu log và kết quả theo source hash. Chuyển harness E2E scratch thành bộ test có base URL/config rõ ràng và guard database local/test.
6. Tạo hai DB fixture độc lập từ cùng seed cho Node và Java. Bản sao production phục vụ rehearsal phải được bảo vệ/ẩn dữ liệu nhạy cảm và tắt external writes.

Đầu ra: API_CONTRACT, SOCKET_CONTRACT, DATA_MAPPING, PROVIDER_CONTRACT, JOB_INVENTORY và fixture version. Gate: mọi entry inventory có owner/use case/test plan; không còn endpoint/worker bị bỏ khỏi danh sách.

## 6 Giai đoạn 1 PoC các rủi ro trước khi triển khai hàng loạt

| PoC | Bằng chứng cần có |
|---|---|
| Mongo mapping | Đọc document cũ, update có kiểm soát, Node đọc lại không mất field/đổi ID/BSON type |
| Transaction | Một giao dịch trừ kho + insert order bị lỗi giữa chừng phải rollback; test concurrent retry và unknown commit |
| JWT/bcrypt | Đăng nhập user/owner/admin, token hai chiều, expired/wrong-role/inactive/Unicode password |
| Socket.IO | Client socket.io hiện tại trên browser/mobile handshake namespace `/chat`, polling rồi upgrade, auth và event payload hoạt động |
| AI/provider | Java gửi đúng request shape đến mock provider; parser đọc payload cũ; ký PayOS webhook theo contract và kiểm tra sai chữ ký |
| Atlas | Java thực thi cùng pipeline `$vectorSearch` trên Atlas staging đã có search index; vector dimension/model không đổi |

Socket.IO khác WebSocket thuần. Đánh giá implementation Java được Socket.IO liệt kê, ưu tiên PoC netty-socketio đang được duy trì; khóa version sau test client thực tế, không chỉ theo README. Có thể cần listener port riêng, sau đó reverse proxy `/socket.io/` cùng origin công khai. Kiểm tra polling query, upgrade headers, sticky session nếu nhiều instance, namespace `/chat`, CORS và payload size. Chưa đạt PoC này thì chưa cam kết hoàn tất Java realtime; Node bridge chỉ là phương án tạm có ghi rõ, không được đánh dấu full migration.

Đầu ra: ADR về Java/Spring versions, transaction/session/retry, Mongo mapping, Socket.IO topology và provider clients. Gate: tất cả PoC đạt hoặc có giải pháp tương thích đã kiểm thử; không để Socket.IO/Atlas tới cuối mới thử.

## 7 Giai đoạn 2 Dựng nền tảng năm Maven module

1. Tạo parent POM và năm child POM, wrapper, BOM, compiler, test plugins, dependency enforcement. Khóa version, không dùng SNAPSHOT dependency production.
2. Dựng application lifecycle, env mapping từ tên biến Node sang Java; không đưa secret vào source. Profile local/test/staging/prod rõ ràng; defaults không tự trỏ DB cũ.
3. Mongo connection/pool/timeouts, explicit mapping và UnitOfWork; health/liveness tách readiness dependency.
4. HTTP error advice, validation/coercion, multipart, CORS, JWT principal và request logging/correlation ID; redact password, token, OTP, provider key.
5. Fake provider adapters và testcontainers/local replica-set fixture. Worker và provider external writes mặc định tắt trong test/shadow.
6. Java REST local dự kiến 5001 so với Node 5000; port socket được quyết định ở PoC. Đây là port phát triển, không đổi public API cuối cùng.

Gate: `mvnw.cmd clean verify` từ parent qua; executable jar start được; health/error/auth/multipart smoke qua; ArchUnit không có dependency sai. Chưa đổi frontend hoặc production.

## 8 Giai đoạn 3 Identity media địa chỉ và dữ liệu đọc nền

Chuyển đăng ký/đăng nhập ba actor, profile/photo, favorite, shops, owner/admin policy, OTP và address book. Xây media/email adapters trước, dùng mock trong test và sandbox riêng khi được phép. Chuyển cả delete-account workflow và media deletion job contract; job chưa chạy production.

Chuẩn hóa các policy đọc billing/subscription và shop eligibility ngay trong giai đoạn này vì catalog, commerce, styling phụ thuộc; không copy lại cùng policy ở từng tầng. Chuyển dataset địa giới và carrier legacy mapping giữ nguyên version/code.

Test bắt buộc: duplicate email, inactive/deleted owner, token cũ, cross-role, quyền shop, OTP hết hạn/sai/tái sử dụng, địa chỉ mặc định unique, thay/xóa địa chỉ, legacy cần xác nhận, ảnh lỗi không làm mất ảnh cũ, xóa tài khoản và truy cập sau xóa, dependency cleanup không xóa nhầm media dùng chung.

Gate: Node/Java auth/address/profile response và DB mutation tương đương; cả web/mobile sử dụng được token và DTO. Dữ liệu thật chưa bị ghi.

## 9 Giai đoạn 4 Catalog và quản lý sản phẩm

Chuyển catalog list/detail/shop/outfits, filter/pagination/sort, published/stock/shop eligibility, sold-count/review enrichment; CRUD sản phẩm/variant, SKU unique, cost-price privacy, archive/restore/bulk, Excel import job và measurement templates.

Giữ các event/job embedding liên quan khi cập nhật sản phẩm; không trả giả thành công cho một import/bulk job chưa triển khai. Việc chạy worker embedding thực tế hoàn tất ở giai đoạn styling nhưng API và trạng thái job phải được kiểm tra xuyên suốt.

Test: mặc định query rỗng, Unicode/regex, min/max price, pagination boundaries, variant inactive/zero stock, plan hết hạn, shop bị xóa, old documents thiếu field, SKU trùng, partial update không mất variants/metadata, file import đúng/sai/lỗi từng dòng, upload lỗi và archive sản phẩm đang có đơn cũ.

Gate: catalog parity và product management E2E qua; không lộ costPrice/private fields; truy vấn có explain/index evidence cho workload chính.

## 10 Giai đoạn 5 Commerce và shipping

Chuyển giỏ, mua ngay preview, chọn địa chỉ, rates, checkout nhiều shop, manual address/save default, COD/bank transfer, order list/detail, shop status, biên lai, hủy/yêu cầu hủy và deadline expiration.

Giữ snapshot sản phẩm/giá/địa chỉ/payment/commission/cycle và thứ tự tính discount/shipping. Địa chỉ và phí từ client phải được kiểm tra lại theo workflow cũ. Chỉ Mongo mutations thuộc transaction được rollback tự động; shipping rate/provider bên ngoài không thuộc transaction. Lập side-effect ledger từng workflow; không gọi tạo vận đơn/thanh toán lần nữa khi chỉ retry commit Mongo.

| Kịch bản quan trọng | Kết quả phải chứng minh |
|---|---|
| Tồn 1, 20 request mua 1 với key khác nhau | Chỉ 1 đơn thành công, tồn 0, không âm |
| Cùng checkout key gửi đồng thời/tái gửi | Không tạo thêm batch/đơn; giữ response/conflict semantics hiện tại |
| Hai key khác nhau cùng một user | Xử lý như hai ý định độc lập; không hứa dedupe theo user |
| Lỗi sau trừ kho, trước insert hoặc dọn giỏ | Rollback cả transaction; không mất kho/ưu đãi |
| Một shop hết hàng trong checkout nhiều shop | Không để một phần đơn commit nếu workflow Node là all-or-nothing |
| Hai checkout tranh ưu đãi | Tối đa một claim hợp lệ, không giảm trùng |
| Hủy đồng thời, worker expire tranh shop confirm | History/hoàn kho/ưu đãi đúng một lần, không ghi đè trạng thái mới |
| Report transfer/confirm paid lặp | Không nhân đôi side effect/billing sync |
| Client timeout sau commit | Tái gửi cùng key tìm lại kết quả cũ |
| Tạo shipping order lỗi sau cập nhật trạng thái | Giữ semantics hiện có, ghi nhận lỗi; không tự hứa rollback provider |

Gate: invariant tests và fault injection qua trên Mongo replica set; DB diff sau từng workflow không có sai khác chưa giải thích. Shipping adapter được test contract và staging riêng.

## 11 Giai đoạn 6 Returns và disputes

Chuyển tạo return từng phần, eligibility theo ngày giao/paid, số lượng đã trả, phân bổ giảm giá VND nguyên, shop approve/reject, return instructions, shipment/proof, receive/restock, refund proof và escalation/admin dispute.

Test: trả vượt số lượng, hai request return đồng thời, ngoài thời hạn, trạng thái không hợp lệ, nhận hàng hai lần, refund hai lần, refund phần giảm giá và phí ship đúng luật, dispute nhiều lần trên một order theo contract, owner khác truy cập, rollback khi restock thất bại. Mock upload lỗi ở từng bước và xác nhận không sinh trạng thái nửa vời.

Gate: customer/shop/admin E2E return-dispute và state/stock/money invariants qua; chứng từ và order history cũ đọc được.

## 12 Giai đoạn 7 Billing PayOS và usage

Chuyển payment plan listing/quote, trial policy hiện tại, create payment/status/webhook, activate/renew/change subscription, cycles, invoices, credit, overage, commission, try-on registration/settlement và reconciliation.

Test: chữ ký/số tiền/orderCode sai, webhook trùng, webhook và polling tranh nhau, unknown/expired payment, callback trễ sau restart/cutover, kỳ tháng ngắn, plan suspended/expired, trial retired, quota boundary, imageCount tăng dần và lặp, cycle chuyển trong lúc task chạy, refund commission. Không thay checksum/canonicalization nếu provider contract không cho phép.

Adapter Java không có SDK tương đương được phép dùng HTTP API chính thức với test ký request/verify response; không gọi frontend để hoàn tất nghiệp vụ thay backend. Chạy PayOS sandbox nếu được provider hỗ trợ và cấu hình cho phép; nếu không có sandbox, tách rõ test mock với live verification và lập kế hoạch phép thử giao dịch kiểm soát trước release. Không coi UI redirect thanh toán thành công là bằng chứng đã xác minh tiền.

Gate: trạng thái payment/subscription/ledger idempotent và rollback-safe; không release live billing chỉ dựa trên mock.

## 13 Giai đoạn 8 Styling fitting RAG và try on

Chuyển fit formulas/measurement normalization/templates/feedback, prompt construction, fashion memory, query embedding, ba collection products/outfits/fashion_rules, review summaries, rerank/premium boost, diversity và fallback modes. Giữ model/config/dimension; không re-embed toàn bộ dữ liệu trong migration ngôn ngữ.

Chuyển try-on catalog/custom/guest, multipart tên cũ, PIAPI/Genlook theo cấu hình hiện tại, task ID/status/result URL parsing, retry/backoff/rate limit, fallback và reconciliation/usage. Không giữ request mở chờ ảnh khi contract cũ trả task ID và polling.

Hai bộ test độc lập:

- Deterministic: query embedding, provider payload và response giả lập cố định; so sánh candidate IDs, filters, scores/policy, fit output, task state, quota settlement với Node.
- Live staging: Atlas có vector index thật, embedding/AI/provider credentials test và budget giới hạn; ghi latency/cost/errors. Với generation ngẫu nhiên so sánh rubric/schema/grounding/đủ loại trang phục/không sản phẩm ảo, không yêu cầu câu văn hoặc score ANN giống tuyệt đối.

Test thêm index unavailable, embedding 429/503, provider pending lâu, failed/completed thiếu output, multiple images, polling lặp, account/provider đổi, task từ Node tiếp tục trên Java và ngược lại khi rollback. Đặc tả persistence hay in-memory registry thực tế của từng provider; không tắt Node khi còn task chỉ phục hồi được từ bộ nhớ Node.

Gate: không gợi ý sản phẩm sai eligibility/budget/stock theo luật, không thu usage trùng, live Atlas pass và có bằng chứng provider staging. Local Mongo fallback pass không thay thế Atlas pass.

## 14 Giai đoạn 9 Conversation và notification

Chuyển REST chat cùng realtime transport đã PoC: actor/ownership, open conversation, cursor history, clientMessageId, text/images/context product/order, read-through/unread, list preview, room và disconnect khi shop/account mất quyền. Chuyển notification API và mọi nơi tạo notification trong workflow, không chỉ màn hiển thị.

Giữ namespace `/chat`, room `user:{id}` và `shop:{shopId}`, event `chat:message.created`, `chat:conversation.updated`, `chat:read`, `chat:unread.updated` với payload theo source. Xác minh chính xác path transport `/socket.io/` từ clients/proxy, không nhầm với namespace.

Test hai browser context customer/owner, nhiều tab, offline/reconnect, unread từ header/dashboard, duplicate send, upload lỗi, expired/revoked token, kết nối tài khoản khác, pagination trùng timestamp. Khi reconnect phải tải lại lịch sử đúng contract; không hứa Socket.IO có exactly-once delivery hoặc cross-instance broadcast nếu chưa có adapter tương ứng.

Gate: web và mobile hiện tại kết nối không sửa giao thức, nhận event không cần reload, không rò dữ liệu giữa user/shop. Không chạy Node chat và Java chat cho hai nửa cuộc hội thoại khi chưa có broadcast bridge; khi cutover chuyển REST và socket như một khối.

## 15 Giai đoạn 10 Reporting admin và các công cụ hỗ trợ

Chuyển revenue/admin/customer/shop analytics, insights, advice/strategy, review aggregation, sold count, event tracking và mọi admin mutation. Đối chiếu timezone, period windows, số đơn được tính, cancelled/refunded revenue, discount, commission, sample/empty result, Growth/Pro visibility và cost/private data.

Script seed/migrate/embed/index/diagnose được phân loại: cần port Java, giữ tool Node tạm, hoặc retired có lý do. Khi giữ Node tool phải tách khỏi server runtime và ghi yêu cầu vận hành; không tuyên bố full Java tooling nếu còn phụ thuộc Node. Diagnostics chỉ bật profile dev và không thay đổi gate hiện tại.

Gate: toàn bộ 183 dòng tracker có implementation và test evidence; provider/middleware/job/script tracker không còn entry mất dấu. Fixture dashboard có expected totals, không chỉ HTTP 200.

## 16 Giai đoạn 11 Worker và khả năng phục hồi

Lịch hiện tại: order deadline khoảng 300000 ms (env override), billing startup + 300000 ms, strategy startup + 3600000 ms, media cleanup startup + 300000 ms. Kiểm kê thêm job sinh từ import/AI/task flows; không suy ra chỉ có bốn job từ server.js.

Cấu hình bật/tắt từng job; mặc định tắt trên instance shadow. Test startup run, overlap, timeout, failure retry, shutdown và restart từ DB state. Không đổi fixedDelay/fixedRate hoặc chạy song song mà chưa xác định semantics. Ban đầu một process giữ quyền chạy job; muốn nhiều instance phải có claim/lease/idempotency hoặc scheduler ownership rõ ràng, không dựa vào mỗi instance tự có timer.

Gate: job chạy bù an toàn, Node và Java không cùng xử lý một tập công việc, quan sát được last-success/failure/duration/backlog.

## 17 Bộ kiểm thử và cách đối chiếu bắt buộc

| Nhóm | Cách kiểm tra | Điều kiện qua |
|---|---|---|
| Domain unit | Bảng test từ luật và edge case Node | Tiền/trạng thái/fit/quota đúng expected |
| Architecture | ArchUnit, dependency rules, Maven build | Không vi phạm chiều phụ thuộc/package |
| HTTP contract | Cùng request gửi lần lượt vào hai DB fixture | Status, JSON, errors, visibility tương đương |
| Mongo integration | Replica set thật, indexes thật | Session, rollback, atomicity, uniqueness đúng |
| Differential workflow | Cùng kịch bản/fixture độc lập trên Node và Java | Response và DB after-state tương đương |
| Concurrency/fault | Barrier đồng thời, lỗi sau từng bước, restart | Không oversell, double refund/claim/usage |
| Provider contract | Mock server, signature fixtures, timeout/errors | Payload và error mapping đúng |
| Browser E2E | Playwright, customer/shop/admin contexts | Luồng có DB assertions và realtime evidence |
| Mobile | API suite + emulator/device smoke | Auth, uploads, checkout, chat, AI polling hoạt động |
| External staging | Atlas/provider test accounts | Tích hợp thật đạt, không chỉ stub |
| Performance | Cùng dataset/hardware/concurrency | Đạt SLO đã chốt, không hy sinh correctness |

Differential runner đóng băng clock/random hoặc chuẩn hóa theo allowlist: ID sinh mới phải được map xuyên response/DB; timestamp phải hợp lệ và thứ tự đúng. Không xóa toàn bộ timestamps/amount/status/array order khỏi diff để làm test qua. Không ép so sánh JWT byte-for-byte; so sánh claims, signature acceptance và expiry. BSON diff phải phát hiện business id sai và metadata `_class` ngoài ý muốn.

Mỗi test ghi scenario ID, source hash, Java build hash, fixture version, profile, timestamp, result và artifact. Không log secret/PII. Báo cáo tách rõ mock, local integration, live staging và manual check.

## 18 Danh sách E2E tối thiểu

Giữ 29 nhóm đã có làm baseline và bổ sung các nhánh chưa được chứng minh. Mỗi nhóm gồm success, validation và ownership/role errors khi phù hợp.

1. Customer đăng ký, onboarding skip/save, profile photo/measurements và login/logout.
2. Owner đăng ký/approval/login, admin login, tài khoản bị khóa/xóa.
3. Reset mật khẩu user/owner qua OTP, sai/hết hạn/lặp và token cũ.
4. Catalog search/filter/pagination, shop detail, favorites, review và fitting.
5. Owner product create/edit/variant/stock, bulk/import, archive/restore, upload lỗi.
6. Address create/edit/delete/default, legacy-v2/carrier confirmation và rates changed.
7. Giỏ add/update/remove, unavailable items, buy-now và multi-shop checkout.
8. COD checkout, discount, stock, cart clearing và duplicate key.
9. Bank transfer evidence, approve/reject/re-report và payment state.
10. Shop confirm/prepare/ship/deliver, shipping provider lỗi và commission update.
11. Customer cancel ngay, request cancel, shop approve/reject, expiry tranh confirm.
12. Partial return, approve/reject, shipment proof, receive/restock, refund proof.
13. Dispute escalation, customer/shop replies, admin quyết định và visibility.
14. Subscription quote/create/callback/status/renew/change, quota/credit/overage/invoice.
15. Stylist prompt/memory/retrieval/diversity/fallback và live Atlas candidate grounding.
16. Try-on catalog/custom/guest, model image, pending/completed/failed, repeated polling và usage.
17. Chat text/image/product/order context, unread/read/reconnect, multiple tabs và revoked owner.
18. Notifications, analytics/revenue/advice và admin mutation theo role.
19. Account deletion, media cleanup retry và các session còn mở.
20. Web mobile viewport và app mobile native có các thao tác chính tương ứng.

Không dùng số lượng 29 hoặc 160 làm tiêu chí duy nhất; một nhóm test có thể bỏ sót nhánh nguy hiểm. Test đang thất bại do selector phải được phân loại và sửa; lỗi ứng dụng phải có regression test. Lỗi nguồn có sẵn được ghi riêng, không âm thầm thay đổi hành vi lúc port.

## 19 Performance và điều kiện release

Giai đoạn 0 đo baseline cho login, catalog list/detail, cart, checkout, chat send và các API report trên cùng môi trường. Ghi p50/p95/p99, error rate, throughput, CPU/RAM, Mongo connections và pool wait. Tách latency provider khỏi latency nội bộ.

SLO cụ thể được chốt sau baseline, trước benchmark Java. Mức cảnh báo ban đầu đề xuất: p95 nội bộ không chậm hơn Node quá 20% trong cùng workload, error rate không tăng và không timeout/pool exhaustion; nếu đạt chênh lệch khác phải có quyết định dựa trên workload, không tự đổi ngưỡng để pass. Có warmup JVM, steady-state và soak tối thiểu 60 phút; rehearsal worker qua ít nhất hai chu kỳ billing/deadline và một chu kỳ strategy hoặc mô phỏng clock.

| Gate cuối | Bằng chứng bắt buộc |
|---|---|
| Phạm vi | 100% entry tracker có đích và test; mọi deviation có quyết định rõ |
| Correctness | Không còn lỗi nghiêm trọng về quyền, stock, money, quota hoặc data loss |
| API | Không còn contract diff ngoài allowlist; web/mobile giữ hoạt động |
| Data | Round-trip document/index phù hợp, Node đọc dữ liệu Java để rollback |
| External | Live staging Atlas, Socket.IO và provider cần thiết đạt |
| Jobs | Ownership, pending task continuation, shutdown/restart và catch-up đạt |
| Performance | Đạt SLO, không rò memory/pool trong soak |
| Operations | Backup restore rehearsal, deploy/rollback rehearsal và observability đạt |

## 20 Chuyển đổi và rollback

### 20.1 Chuẩn bị staging và shadow

Deploy Java với test/staging DB riêng, workers off khi shadow, mock hoặc provider sandbox. Shadow production chỉ replay endpoint đã phân loại thật sự read-only; GET không tự đồng nghĩa an toàn. Ví dụ polling payment/try-on có thể settle state hoặc gọi provider. Không replay checkout, chat send, webhook, account deletion hoặc upload vào cả hai backend.

Diễn tập đầy đủ trên bản sao: Node tạo dữ liệu và task, chuyển Java tiếp tục; Java tạo/cập nhật dữ liệu rồi Node đọc và tiếp tục sau rollback. Kiểm tra pending payment, transfer, return, try-on và email/reset. Export backup thành công chưa đủ; phải restore thử và xác minh.

### 20.2 Cutover chính thức

1. Chốt release hash, artifact Node/Java, env mapping, index manifest, người vận hành và ngưỡng rollback. Chỉ bắt đầu sau khi gates đạt và có quyết định triển khai riêng.
2. Backup/snapshot và ghi mốc đối soát order/payment/stock/ledger/tasks. Không tự restore backup vào DB live khi có giao dịch mới.
3. Chặn request ghi mới bằng maintenance/routing, ngừng cron/worker Node và chờ request đang chạy drain. Đặc biệt xử lý in-memory provider tasks; chưa có cách tiếp tục thì giữ thời gian drain hoặc adapter recovery đã thử.
4. Webhook vẫn có thể tới khi maintenance. Giữ endpoint xử lý bởi đúng một owner tới lúc chuyển, hoặc dùng buffer/durable receipt đã triển khai; trả thành công chỉ khi đã xử lý/lưu bền vững. Nếu dựa vào provider retry phải kiểm tra cơ chế thực tế. Không trả 200 rồi bỏ callback.
5. Chuyển public REST và Socket.IO routing sang Java; namespace/socket path giữ nguyên qua proxy. Disconnect/reconnect client có chủ đích và xác nhận history/unread khôi phục.
6. Bật đúng một owner Java cho jobs/webhooks, chạy health/auth/catalog/read smoke, sau đó một giao dịch fixture/kiểm soát được phép; mở lại ghi khi invariants đạt.
7. Theo dõi error rate, latency, DB pool, orders/stock/ledger drift, provider callbacks và job backlog. Kiểm tra ngay sau mở, sau một giờ và sau 24 giờ; subscription/quota còn cần theo dõi qua ranh giới chu kỳ tương ứng.

Không canary ngẫu nhiên hai backend cùng ghi và emit socket trên DB chung nếu chưa có thiết kế phối hợp. Trong migration này ưu tiên maintenance cutover có thời gian drain rõ ràng.

### 20.3 Rollback

Kích hoạt khi phát hiện sai quyền/dữ liệu/tiền/tồn kho, callback bị mất, chat không tương thích hoặc vượt ngưỡng SLO đã chốt. Đóng ghi, tắt Java workers, drain request, chuyển REST/socket/webhook owner về Node, bật lại một owner Node rồi kiểm tra pending work.

Giữ nguyên DB chứa giao dịch đã commit; rollback code không hủy thanh toán, email, ảnh hoặc vận đơn đã tạo. Đối soát side effects và sửa dữ liệu có kiểm soát nếu cần. Restore toàn bộ DB là phương án khôi phục riêng có nguy cơ mất giao dịch mới, không phải nút rollback mặc định.

Gate rollback: Node xác thực token Java, đọc document Java, không phát sinh double charge/stock restore/usage, tiếp tục được task/callback. Nếu một thay đổi schema không tương thích Node thì không được đưa vào release migration này.

## 21 Risk register và quyết định còn phải xác minh

| Rủi ro | Mức | Kiểm soát và bằng chứng |
|---|---|---|
| Nhầm Socket.IO với WebSocket | Chặn release | PoC client web/mobile nguyên trạng; proxy transports/reconnect |
| Mapping id/BSON/class metadata | Chặn release | Old-document fixtures, targeted updates, Node round-trip |
| Transaction/retry semantics khác Node | Chặn release | Fault injection, commit-unknown và concurrency invariants |
| JWT owner khác claim user/admin | Cao | Token hai chiều, role và active-account tests |
| Double callback/worker/usage | Chặn release | Một owner vận hành, unique claims, idempotency tests |
| Provider SDK Java không tương đương | Cao | HTTP adapter + contract/signature fixtures + sandbox |
| Atlas local test không đại diện | Cao | Staging Atlas có index thật, query/filter parity |
| Genlook/try-on task state in-memory | Chặn cutover | Inventory state, continuation PoC, drain/recovery |
| JS coercion/null/number khác Java | Cao | Edge-case goldens và BSON/JSON diff |
| Excel/media/delete-account bị bỏ sót | Cao | Tracker riêng và failure/cleanup tests |
| Port đúng happy path nhưng thiếu old aliases | Cao | Runtime HTTP inventory và consumer web/mobile scan |
| Dữ liệu/logic Node thay đổi khi migrate | Cao | Source fingerprint, change log, rebaseline trước gate |

Cần chốt ở giai đoạn 0–1: version dependency cụ thể; credentials sandbox và ngân sách phép thử ngoài; môi trường Atlas staging; cách triển khai reverse proxy Socket.IO; khả năng tiếp tục task đang chạy; SLO dựa trên baseline và phương án lịch cutover. Các mục này không cản việc dựng inventory/fixture, nhưng cản release nếu chưa có đáp án được thử.

## 22 Quy trình hoàn thành một phần và bàn giao

Mỗi phần đi theo một vòng: đặc tả hành vi Node → fixture/golden → domain/application Java → adapter/controller → contract/DB/concurrency tests → E2E phù hợp → cập nhật tracker và log. Không dồn test tới cuối dự án và không chuyển giai đoạn chỉ vì code compile.

Tracker ghi source entry, Java class, endpoint/job, dependency, fixture, test ID, trạng thái, evidence và deviation. Trạng thái: PLANNED, IN_PROGRESS, IMPLEMENTED, VERIFIED, BLOCKED. IMPLEMENTED chưa có nghĩa đã qua gate. Các API nhiều use case cần liên kết hai chiều để tránh test một endpoint nhưng sót chức năng nội bộ.

Deliverables cuối: source năm module, wrapper/build/run docs, env example không secret, contract và data mapping, test suites và fixtures, dependency/ADR, provider/jobs/script inventory, báo cáo parity/E2E/performance, runbook deploy/rollback và danh sách giới hạn còn lại. CI tối thiểu chạy build/unit/architecture/contract/Mongo integration; provider live staging tách job kiểm soát credential và chi phí.

Không đặt lịch hoàn thành tuyệt đối trước khi PoC Socket.IO/Atlas/transaction xong. Ước lượng và chia milestone sau khi giai đoạn 0–1 xác định khối lượng thật; release gate có ưu tiên cao hơn lịch dự kiến.

## 23 Tài liệu kỹ thuật chính thức

- [Spring Boot](https://spring.io/projects/spring-boot/) và [system requirements](https://docs.spring.io/spring-boot/system-requirements.html): kiểm tra compatibility trước khi khóa BOM/JDK.
- [Spring Data MongoDB sessions and transactions](https://docs.spring.io/spring-data/mongodb/reference/mongodb/client-session-transactions.html): cấu hình transaction, session và xử lý lỗi/retry. Native collection API cần truyền session đúng khi không qua session-aware template.
- [Socket.IO introduction](https://socket.io/docs/v4/): giao thức Socket.IO và danh sách implementation server Java; WebSocket thuần không thay trực tiếp được Socket.IO.
- [netty-socketio](https://github.com/socketio4j/netty-socketio): ứng viên implementation Java cần PoC, không phải dependency đã được xác nhận cho Miroir.

Các nguồn là hướng dẫn cho thiết kế kỹ thuật. Tương thích Miroir được quyết định bởi source/contract và bằng chứng kiểm thử của chính dự án.
