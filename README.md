# Miroir Java

Runtime hiện tại: **Nginx 5003 → hai API 5101/5102 và một worker 5103**, Redis/generation dùng chung, counter hot riêng từng JVM, chat/Socket.IO tạm tắt. Chạy/dừng, kiến trúc và kiểm thử: [DISTRIBUTED_DEPLOYMENT.md](docs/DISTRIBUTED_DEPLOYMENT.md). Frontend dùng bản sao `../miroir/frontend-java` trên cổng 5175.

Login và OTP/quên mật khẩu hiện có giới hạn IP ở Nginx và quota Redis chung giữa hai API; xem [AUTH_RATE_LIMIT.md](docs/AUTH_RATE_LIMIT.md) về ngưỡng, HTTP 429/Retry-After, Redis auth riêng 6381 và kết quả test.

Backend Spring Boot 4.2 / Java 21, giữ MongoDB, route và nghiệp vụ của Miroir. JSON response được chuẩn hóa thành success/message/code/result theo thay đổi đã thống nhất. Runtime xử lý bằng Java; không gọi backend Node hay chạy JavaScript để xử lý nghiệp vụ.

## Cấu trúc

| Module | Trách nhiệm |
| --- | --- |
| `miroir-domain` | Aggregate/VO có kiểu: Order, Cart, Product, Shop, Account, ReturnRequest, Dispute, Conversation và các model Billing; repository contract và domain policy. Không phụ thuộc Spring/Mongo/HTTP. |
| `miroir-application` | Use case riêng theo thao tác và các port có kiểu. Các thao tác ghi dùng `@Transactional`; `*Support` điều phối use case, query projection và tích hợp. |
| `miroir-infrastructure` | Spring Data MongoDB (`MongoTemplate`, document có kiểu, `MongoTransactionManager`), JWT/bcrypt, POI Excel, Cloudinary, PayOS SDK, Gemini/Groq, PiAPI/Genlook, GHN/GHTK, Resend và Socket.IO. |
| `miroir-controller` | Route, xác thực request, multipart, rate limit, chuyển dữ liệu và lỗi sang HTTP. |
| `miroir-start` | Điểm chạy, cấu hình dependency injection, tạo index và lịch worker. |

Hướng phụ thuộc: controller → application → domain; infrastructure triển khai repository của domain và port của application; start ghép các thành phần. Đây là modular monolith theo DDD. Checkout, Cart, tồn kho, Billing/thanh toán, cập nhật Product/Shop, xác thực/profile, vòng đời Order, trả hàng và khiếu nại đã xử lý dữ liệu nghiệp vụ có kiểu. Mongo mapper giữ nguyên collection, schema và dữ liệu cũ. Refactor toàn bộ backend vẫn đang tiếp tục: bảo trì/import catalog, cấu hình/tạo vận đơn, hội thoại, styling và một số phép tính báo cáo còn đường xử lý `Map`. Các JSON projection tương thích và payload provider linh hoạt được giữ ở biên tích hợp. Tiến độ và log mới nhất nằm trong `work/spring-data-oop-progress.json`; các tài liệu DDD trước đó mô tả từng mốc lịch sử.

Transaction dùng `@Transactional(transactionManager = "mongoTransactionManager")` trên Spring bean và `MongoTemplate` dùng chung database factory. `UnitOfWork` tùy biến đã được loại bỏ. Các worker vẫn chia transaction theo từng đơn hàng/hóa đơn/dòng import; gửi email và gọi provider được giữ ngoài các transaction ghi tương ứng. Retry toàn transaction chỉ dành cho `TransientTransactionError`; `UnknownTransactionCommitResult` chỉ retry commit, tránh thực hiện lại nghiệp vụ khi kết quả commit chưa rõ.

API protected dùng Spring Security stateless JWT, `@PreAuthorize` và `@AuthenticationPrincipal`. Giữ token user/shop/admin hiện có; ownership/subscription vẫn được kiểm tra trong nghiệp vụ. Xem [thiết kế bảo mật và kết quả kiểm thử](docs/SPRING_SECURITY.md), gồm khác biệt 401 trước validation với request chưa xác thực.

Các workflow bảo trì đã có model/contract/use case riêng cho đóng tài khoản, dọn ảnh, seed admin, migration gói legacy, đối soát hoàn tiền, nhắc chuyển khoản quá hạn và báo cáo định kỳ. Xem [thiết kế và kiểm thử bảo trì](docs/DDD_MAINTENANCE.md).

Vòng rà soát toàn backend tiếp theo đã hoàn thiện PaymentCheckout, OTP, AddressBook, ShippingConfiguration, review/feedback, notification, favorite, lệnh admin và catalog job. Query facade dùng `ReadStore` chỉ đọc; application không gọi ghi document trực tiếp. Xem [báo cáo DDD toàn backend và kiểm thử mới nhất](docs/DDD_FULL_AUDIT.md).

Checkout nhận `CheckoutRequest`, chuyển thành `CheckoutCommand` bằng user ID đã xác thực rồi gọi use case; không truyền raw request Map vào application checkout. Xem [typed checkout và kiểm thử tương thích](docs/CHECKOUT_TYPED_INPUT.md).

Các HTTP input còn lại (JSON, query và multipart) đã chuyển sang DTO + command/query có kiểu, bao gồm các input lồng nhau và trường PATCH có presence. Xem [phạm vi, bridge tương thích và kiểm thử](docs/TYPED_BACKEND_INPUTS.md).

Các bridge `legacyInput()` đã được loại bỏ; validation/normalization xử lý trực tiếp command và truyền model có kiểu đến adapter. Xem [typed processing, phạm vi Map còn lại và kết quả kiểm thử](docs/TYPED_PROCESSING.md).

Input thông thường được Jackson bind trực tiếp thành command/query của application; đã bỏ 50 DTO trùng cấu trúc và 8 mapper dư thừa. Chỉ giữ request/mapper riêng cho checkout và webhook PayOS. Không có `HttpField`, `InputField` hay deserializer riêng trên từng field. Xem [thiết kế và kiểm thử mới nhất](docs/DIRECT_COMMAND_INPUTS.md); các tài liệu `PLAIN_INPUTS`, `DIRECT_DTO_BINDING` và `NULL_UPDATE_CONTRACT` ghi lại những giai đoạn trước.

Hợp đồng cập nhật mới coi thiếu/null là giữ nguyên; đã bỏ HttpField khỏi 172 property văn bản và thêm DELETE rõ ràng cho giá vốn/ảnh. Frontend dành cho Java được tách sang `../miroir/frontend-java` (dev port 5175). Xem [quy ước cập nhật và kết quả kiểm thử](docs/NULL_UPDATE_CONTRACT.md).

Các JSON response dùng `ResultMessage<T>` và `ResultUtil`; lỗi được xử lý tập trung bằng `@RestControllerAdvice`. `frontend-java` đã được đồng bộ; frontend gốc giữ nguyên. Xem [thiết kế response và kiểm thử](docs/TYPED_API_RESULTS.md).

## Chạy

Cần JDK 21 và MongoDB replica set/Atlas hỗ trợ transaction. Maven Wrapper được kèm theo.

```powershell
Copy-Item .env.example .env
# Điền cấu hình trong .env, đặc biệt MongoDB và JWT secret.
./run.ps1 Build
./run.ps1 Run
```

API ở `http://localhost:5001/api`; Socket.IO v4 namespace `/chat` trên cổng 5002. Khi chạy frontend thử nghiệm, đặt `VITE_API_BASE_URL=http://localhost:5001/api` và `VITE_SOCKET_URL=http://localhost:5002`. Để giữ nguyên URL cho các client khi chuyển hệ thống, dùng cùng public ingress cho `/api` và `/socket.io`; có cấu hình tham khảo tại `deploy/nginx.conf.example`. Cấu hình ingress chưa được triển khai.

Spring không tự đọc `.env`; script `run.ps1` nạp file này vào process, hoặc truyền biến môi trường trực tiếp khi chạy jar. Không sao chép secret vào source control. Để token cũ còn hiệu lực, giữ nguyên JWT secrets.

Tạo/cập nhật admin chỉ khi chủ động chạy lệnh sau, không tự seed khi server khởi động:

```powershell
$env:ADMIN_EMAIL='admin@example.test'
$env:ADMIN_PASSWORD='your-password'
./run.ps1 SeedAdmin
```

## Kiểm thử

Redis cache cho catalog trên một instance: [cấu hình, cache miss, invalidation và giới hạn nhất quán](cache/README.md).

Giám sát API/JVM và MongoDB dùng Actuator/Micrometer, Prometheus và Grafana. Xem [cấu hình, dashboard, giới hạn Atlas Free/Flex và cách chạy](monitoring/README.md).

Đo chịu tải catalog bằng k6: [cách cài, tăng RPS, ngưỡng dừng và đọc kết quả](load-tests/catalog/README.md). Các bài này chạy riêng với JUnit; không tự phát tải khi chạy Maven verify.

```powershell
$env:MIROIR_TEST_MONGO_URI='mongodb://127.0.0.1:27029/?directConnection=true'
./run.ps1 Verify
```

Các integration test chỉ nhận URI localhost, tạo database UUID riêng rồi dọn database của chính test. Nếu thiếu biến trên, Mongo integration test sẽ bị skip; cần xem số skipped để đánh giá kết quả. Test HTTP migration sử dụng hai bản database local, được lưu tại `tools/compatibility` và cần source Node reference, không nằm trong runtime Java. Xem `docs/VALIDATION.md` để phân biệt kiểm thử đã chạy với phần chưa xác nhận.

## Chuyển đổi và rollback

Đợt thay đổi response này không thay runtime backend đang chạy hoặc sửa frontend gốc/mobile; chỉ đồng bộ bản sao frontend-java. Giữ `WORKERS_ENABLED=false` trong thời gian đối chiếu. Khi thực hiện cutover, chỉ một backend nhận traffic ghi/webhook và chạy worker. Chuyển ingress về Node là hướng rollback; dữ liệu ghi sau cutover phải được kiểm tra tương thích trước khi rollback. Không chạy hai bộ worker đồng thời trên DB production.

Các collection, business ID, BSON `_id` và trường không liên quan được giữ lại; không tạo bảng SQL hay ghi `_class`. Khởi động Java tạo lại 44 index từ source và gỡ index dispute cũ như Node. Vector Search vẫn yêu cầu các Atlas index hiện có, không tự tạo bởi bộ index B-tree này.

Đã kiểm tra cấu hình thật của backend cũ: xem `docs/LIVE_PROVIDER_REPORT.md` và cập nhật Gemini/RAG tại `docs/STYLING_VALIDATION.md`. Launcher `tools/start-live-check.ps1` mở Java trên 5003/5004 với adapter thật, tắt worker và việc tự tạo index để kiểm tra song song. Nó không chuyển frontend hoặc traffic đang chạy sang server này. Live probe nằm ngoài bộ JUnit mặc định; chọn `-IncludeGemini` để gọi Gemini thật.

Kế hoạch gốc ở `docs/MIGRATION_PLAN.md`; `docs/use-case-tracker.csv` ánh xạ 183 export sang code Java. Trạng thái ánh xạ không có nghĩa mọi nhánh đã đạt parity hoặc đã kiểm thử trên production.

## Cập nhật ảnh sản phẩm — 10/12/2026

Worker hỗ trợ phân tích ảnh thành gợi ý để shop duyệt và tạo image embedding riêng, không chặn thao tác lưu sản phẩm. Stylist hợp nhất ứng viên text/ảnh qua RRF, giữ các bộ lọc nghiệp vụ. Xem [PRODUCT_IMAGE_AI.md](docs/PRODUCT_IMAGE_AI.md) để sử dụng, cấu hình Atlas, retry và xem giới hạn kiểm chứng. Runtime local hiện dùng Nginx 5003 → API 5101/5102 và worker 5103; giao diện `frontend-java` cổng 5175, chat tắt. Hướng dẫn migration/cutover cũ ở trên là tài liệu lịch sử, không thay thế cấu hình cụm hiện tại.

## Cập nhật Transactional Outbox cho Catalog Cache — 13/12/2026

Bổ sung collection `catalog_cache_outbox` ghi trong cùng Mongo transaction của các luồng ghi ảnh hưởng public catalog (sản phẩm, tồn kho, đơn hàng, shop, chủ shop/gói dịch vụ, đánh giá) và worker `WorkerSchedule.catalogCacheOutbox` gom lô xoay generation Redis có lease/token fencing và backoff khi Redis gián đoạn; giữ `CatalogCacheInvalidationListener` làm fast-path. Xem [CATALOG_CACHE_OUTBOX.md](docs/CATALOG_CACHE_OUTBOX.md).
