# Miroir — ghi chú triển khai và bằng chứng để viết CV

Cập nhật: 08/12/2026. Đây là hồ sơ kỹ thuật dùng để chọn nội dung cho CV/phỏng vấn, không phải CV hoàn chỉnh. Chỉ dùng các thành tích phù hợp phần công việc bạn trực tiếp tham gia và có thể giải thích.

## 1. Giới thiệu dự án

Miroir là ứng dụng thương mại điện tử thời trang, có catalog, quản lý shop/sản phẩm/biến thể/tồn kho, giỏ hàng, checkout, đơn hàng, thanh toán, hoàn hàng và các tích hợp AI styling/virtual try-on. Backend được migrate từ Node.js sang Java Spring Boot; frontend React được tách thành `frontend-java` để đồng bộ API và kiểm thử độc lập với frontend cũ.

Mô tả ngắn bằng tiếng Anh:

> Miroir is a fashion e-commerce application with catalog browsing, seller inventory management, checkout, payments, returns, and AI-assisted styling integrations. Its Java backend uses a layered modular monolith, MongoDB, shared Redis caching, and a separate background worker.

## 2. Công nghệ đã sử dụng

| Nhóm | Công nghệ / cách dùng |
| --- | --- |
| Backend | Java 21, Spring Boot, Maven multi-module |
| API và security | Spring MVC, Spring Security, JWT, `@PreAuthorize`, `@AuthenticationPrincipal`, `@RestControllerAdvice` |
| Database | MongoDB Atlas, Spring Data MongoDB, MongoTemplate, native transactions trên replica set |
| Cache | Redis, Spring Data Redis/Lettuce, Redisson RLock, Caffeine cho bộ đếm hot trong RAM |
| Deployment development | 2 API JVM + 1 worker JVM, Nginx load balancing, Docker Compose cho Redis/Nginx/monitoring |
| Observability | Micrometer, Prometheus, Grafana; HTTP latency/error/throughput, JVM, Mongo command duration và connection pool |
| Frontend | React, Vite; bản `frontend-java` để tích hợp với backend Java |
| Verification | JUnit, MongoDB replica-set integration tests, Redis integration tests, Playwright browser E2E, HTTP regression scripts |
| Load testing | k6; JMeter được sử dụng/hướng dẫn trong quá trình kiểm tra tải |

## 3. Những gì đã triển khai và thay đổi

### Migration và cấu trúc backend

- Migrate backend Node.js sang Spring Boot, tái sử dụng MongoDB hiện có và đồng bộ frontend với API Java.
- Chia thành năm module: `miroir-controller`, `miroir-application`, `miroir-domain`, `miroir-infrastructure`, `miroir-start`.
- Tách HTTP/controller, application use case/command, nghiệp vụ và adapter tích hợp/persistence theo hướng DDD.
- Refactor các luồng ưu tiên như Order, Cart, tồn kho và Billing sang model/repository có kiểu; dùng Spring Data MongoDB và `@Transactional` thay custom UnitOfWork.
- Chuẩn hóa kết quả API thành `success/message/code/result`; tập trung xử lý exception bằng `@RestControllerAdvice` và cập nhật `frontend-java` tương ứng.
- Đơn giản hóa input binding: các request trùng command nhận command trực tiếp; giữ DTO/mapper khi có nhu cầu chuyển đổi transport thực sự.

Bằng chứng: [kế hoạch migration](MIGRATION_PLAN.md), [audit DDD](DDD_FULL_AUDIT.md), [typed API results](TYPED_API_RESULTS.md), code trong năm module.

Lưu ý khi viết CV: không ghi “toàn bộ backend không còn Map” hoặc “DDD thuần 100%”. Một số projection, reporting và boundary tương thích vẫn dùng Map; dự án đang áp dụng phân tầng/DDD thực dụng.

### Xác thực và phân quyền

- Dùng Spring Security filter chain để xử lý bearer token, xác thực account và thiết lập principal/roles.
- Phân quyền API bằng `@PreAuthorize`; nhận tài khoản hiện tại bằng `@AuthenticationPrincipal`.
- Giữ kiểm tra quyền sở hữu tài nguyên ở application/domain workflow, bên cạnh kiểm tra role tại API boundary.
- Bảo vệ Actuator metrics bằng credential riêng; chặn endpoint nhạy cảm và không đưa metrics ra gateway công khai.

Bằng chứng: [Spring Security](SPRING_SECURITY.md), `MonitoringSecurityConfig`, `GlobalExceptionHandler`, security tests.

### Checkout, tồn kho và idempotency

- Checkout kiểm tra lại giá/tồn kho từ MongoDB, không tin dữ liệu catalog cache.
- Giảm tồn kho bằng update có điều kiện, kết hợp transaction để tránh overselling và hoàn tác khi workflow thất bại.
- Lưu trạng thái/idempotency checkout trong MongoDB để retry cùng key không tạo thêm đơn/trừ tồn kho lặp lại.
- Kiểm tra cạnh tranh giữa hai API instance cho món cuối cùng và cùng idempotency key.

Bằng chứng: checkout use case/repositories, Mongo integration tests và [HTTP validation hiện tại](../work/swr-http-validation.json).

Không ghi idempotency checkout đang dùng Redis: cơ chế này nằm ở MongoDB. Distributed lock cache không phải khóa bảo vệ thanh toán/tồn kho.

### Hai API instance và worker

- Chạy cùng một backend artifact ở hai instance API qua Nginx; worker là tiến trình riêng nhận/chạy job nền lưu trong MongoDB.
- Chia sẻ MongoDB, Redis payload và generation giữa các tiến trình; counter hot vẫn nằm trong RAM từng API.
- Tách scheduler/job nghiệp vụ khỏi các API để không chạy lặp job trên cả hai instance.
- Kiểm tra worker dừng/khởi động lại và Nginx chuyển request sang API còn hoạt động.
- Chat/Socket.IO đang tạm tắt theo phạm vi triển khai; không tuyên bố đã hoàn thiện chat nhiều instance.

Bằng chứng: [deployment](DISTRIBUTED_DEPLOYMENT.md), `tools/start-distributed.ps1`, `deploy/distributed/nginx.conf`, HTTP outage/failover tests.

Đây là distributed deployment của modular monolith trên cùng máy development, không phải microservices hay một cụm production HA trên nhiều máy vật lý.

### Distributed cache và chống cache stampede

- Cache các projection catalog: list/search/filter/pagination sản phẩm, outfits, public shop và chi tiết sản phẩm hot.
- Dùng bộ đếm Caffeine trong RAM để chỉ cho phép lưu detail khi đủ hot: mặc định 3 lượt/60 giây, theo dõi tối đa 10.000 ID/JVM.
- Redis dùng chung payload; TTL có jitter để giảm tình trạng nhiều key hết hạn cùng lúc.
- Invalidation dùng generation UUID chia sẻ qua Redis; loader cũ không được publish sang generation mới.
- Thay single-flight/polling tự viết bằng Redisson RLock. Bản hiện tại không còn single-flight trong JVM.
- Publish kiểm tra owner khóa và generation nguyên tử bằng Lua; owner hết lease không được ghi cache hoặc nhả khóa của owner mới.

Bằng chứng: [cơ chế cache hiện tại](REDIS_CACHE_LOCK.md), `RedisCatalogReadCache`, `HotProductAdmission`, các Redis integration tests.

### Stale-while-revalidate và bảo vệ DB khi cache trống — đợt hiện tại

- Phân biệt soft expiry và hard expiry: mặc định fresh khoảng 30–33 giây, cho phép dùng stale thêm 60 giây trong cùng generation.
- Dùng Redis server time để phân loại fresh/stale nhất quán giữa các instance.
- Trả payload stale hợp lệ ngay và refresh nền; chỉ task giữ Redisson lease mới gọi loader refresh.
- Executor refresh có giới hạn: mặc định 2 thread và queue 32 task mỗi JVM; queue đầy không làm request stale thất bại.
- Task kiểm tra lại generation/payload sau khi lấy khóa; bỏ qua nếu task khác đã refresh hoặc generation đã đổi.
- Refresh lỗi giữ bản cuối cùng đến hard expiry, không tự kéo dài thời hạn stale.
- Cache trống chờ khóa hết hạn thì kiểm tra lại lần cuối; vẫn không có dữ liệu trả HTTP 503 với `Retry-After: 1`, không fallback DB.
- Redis không xác minh được generation cũng trả 503 cho catalog cache-enabled để tránh dồn tải xuống MongoDB.
- Controller vẫn ghi một sự kiện view cho từng request chi tiết thành công; refresh nền và request 503 không tạo view giả.

Bằng chứng: [SWR HTTP validation](../work/swr-http-validation.json), [JUnit log](../work/swr-java-verify.log), [tổng hợp SWR](../work/swr-validation.json).

Giới hạn cần hiểu khi phỏng vấn: lease cố định có thể hết trước tác vụ, Redis có thể evict khóa; không cam kết tuyệt đối đúng một truy vấn DB trong mọi failure mode. Mongo commit và Redis invalidation không phải distributed transaction. Các giá trị TTL/wait/lease hiện là cấu hình cần đo và điều chỉnh, không phải một chuẩn áp dụng cho mọi hệ thống.

### Monitoring và kiểm thử

- Đo HTTP throughput, error rate và latency histogram/p95 theo route bằng Micrometer/Prometheus; dựng Grafana dashboard.
- Theo dõi MongoDB từ phía driver/backend: command rate/duration/error, connection checked out và thread chờ connection.
- Kiểm tra quyền truy cập metrics, Prometheus scrape và các dashboard query.
- Dùng test MongoDB replica set/Redis thật cho transaction, concurrency, lease ownership, generation và TTL.
- Chạy E2E bằng Chrome/Playwright qua frontend thực tế và gateway Nginx; provider mock chỉ sử dụng trong fixture test.

Không ghi đã giám sát đầy đủ CPU/RAM/replication server của Atlas Free/Flex: dashboard hiện chủ yếu là góc nhìn client MongoDB từ backend.

## 4. Kết quả kiểm thử và bằng chứng

Đã chốt toàn bộ kiểm thử đợt SWR. Báo cáo tổng hợp: [swr-validation.json](../work/swr-validation.json). Các test ghi dữ liệu/outage chạy trên fixture MongoDB localhost; smoke frontend/monitoring sau triển khai dùng Atlas thật và không đặt đơn/gọi provider tính phí.

| Phạm vi | Kết quả đã có | Bằng chứng |
| --- | --- | --- |
| Maven verify | 2.170 test; 0 failure/error/skipped | `work/swr-java-verify.log` |
| Redis SWR | 40 stale readers không chờ loader; một background loader trong điều kiện lease bình thường | `RedisCacheLockIntegrationTest` |
| Cold-timeout HTTP | 40 request nhận 503 + Retry-After; 0 fallback loader; 0 view | `work/swr-http-validation.json` |
| Liên instance/worker/Nginx | 16 tình huống HTTP đạt | `work/swr-http-validation.json` |
| Analytics HTTP | 124 detail request thành công = 124 view events | `work/swr-http-validation.json` |
| Invalidation | Sản phẩm archived trả 404 ở cả hai API, không lấy lại stale generation cũ | `work/swr-http-validation.json` |
| Checkout | Không oversell; cùng key tạo một đơn; dùng giá/tồn kho DB dù cache cũ | `work/swr-http-validation.json` |
| Queue refresh | Queue đầy vẫn trả stale; task queued của generation cũ không gọi loader | `RedisCatalogReadCacheTest` |
| Browser E2E fixture | 34 bước UI + 4 đối chiếu dữ liệu, tất cả đạt | `work/swr-browser-summary.json`, `work/swr-data-checks.json` |
| Frontend thật qua Nginx/Atlas | 9 kiểm tra đạt | `work/swr-live-frontend.json` |
| Monitoring/security | 10 kiểm tra đạt | `work/swr-monitoring.json` |
| Runtime cụm | 2 API + 1 worker UP; payload dùng chung; gateway đi cả hai API | `work/swr-live-smoke.json` |
| Kiểm tra kiến trúc | 742 file Java đạt các rule dependency/boundary của dự án | `tools/verify-architecture.ps1` |

## 5. Số đo tải lịch sử — không phải benchmark của bản SWR hiện tại

Các số sau được đo ngày 07/12/2026 trên bản **một instance trước khi chuyển sang Redisson/SWR và hai API + worker**. Workload catalog lặp lại, cache warm, chạy trên máy development; không đại diện cho checkout, toàn bộ hệ thống hoặc số người dùng thực tế tối đa.

| Cấu hình | Tải | Thời gian | Successful requests/s | p95 | Tỷ lệ lỗi |
| --- | ---: | ---: | ---: | ---: | ---: |
| Cache off | 200 VU | 120s | 25,08 | 10.021,80 ms | 0% |
| Redis cache on | 200 VU | 120s | 2.840,87 | 127,93 ms | 0% |
| Redis cache on | 400 VU | 120s | 2.886,49 | 203,53 ms | 0,0101% |
| Redis cache on | 800 VU | 120s | 2.496,34 | 380,23 ms | 0,1021% |
| Redis cache on | 1.000 VU | 120s | 2.904,86 | 353,51 ms | 0,1463% |

Trong so sánh 200 VU cùng bài đo, Mongo command giảm từ 18.188 xuống 220. Không diễn giải thành “mọi Mongo query giảm như vậy”, vì request volume và phân bố cache hit của hai lượt có khác nhau.

Bằng chứng:

- [Comparison summary](../work/cache-load-comparison/2026-12-07T15-33-27-797Z/comparison-summary.json).
- [High concurrency summary](../work/cache-load-high-concurrency/2026-12-07T15-54-01-262Z/high-concurrency-summary.json).

Không ghi “hệ thống chịu được tối đa 1.000 người dùng”, “1.000 request đều thành công” hoặc “SWR tăng throughput lên 2.900 RPS”. Chưa benchmark lại bản SWR hiện tại; 1.000 VU là mô hình tải thử, không phải kết luận công suất tuyệt đối.

## 6. Các câu description tiếng Anh có thể chọn

Chọn 3–5 ý phù hợp JD và phần việc thực tế, không đưa nguyên cả danh sách vào CV.

- Migrated a fashion e-commerce backend from Node.js to a five-module Spring Boot application, organizing controllers, use cases, domain logic, and infrastructure adapters while maintaining existing business workflows.
- Implemented JWT authentication and role-based API authorization with Spring Security, retaining resource ownership checks in business workflows.
- Implemented transactional checkout and conditional MongoDB inventory updates, with persistent idempotency to prevent duplicate orders across API instances.
- Deployed two API instances and a dedicated background worker behind Nginx, sharing MongoDB and Redis and validating API failover and worker recovery.
- Implemented Redis catalog caching with per-instance hot-product admission, TTL jitter, generation-based invalidation, and Redisson distributed locking.
- Added stale-while-revalidate caching with bounded background refresh and generation-safe publication; returned retryable HTTP 503 responses on cold-cache lock timeouts to prevent uncontrolled database fallback.
- Built Prometheus/Grafana observability for HTTP latency, throughput, errors, JVM resources, and MongoDB command and connection-pool metrics.
- In a historical single-instance warm-cache catalog benchmark at 200 virtual users, measured throughput increasing from approximately 25 to 2,841 successful requests/s and p95 latency decreasing from 10.02 s to 128 ms after enabling Redis caching.

- Validated the implementation with 2,170 passing Java tests, 34 browser E2E checks, and 16 cross-instance HTTP scenarios covering cache refresh, cold-timeout rejection, inventory races, idempotency, worker recovery, and API failover.
- Verified that 40 concurrent cold-cache waiters returned retryable HTTP 503 responses without invoking fallback loaders, while 40 stale reads preserved all view events and a single background loader refreshed the shared payload.

Khi dùng số benchmark lịch sử, phải giữ các điều kiện “catalog”, “warm cache”, “single instance” và “200 virtual users”.

## 7. Gợi ý diễn giải khi phỏng vấn

1. **Vấn đề:** catalog đọc lặp lại làm tăng MongoDB I/O và độ trễ khi tải cao.
2. **Cache:** Redis chia sẻ payload; counter RAM chỉ quyết định admission, không lưu toàn bộ sản phẩm trong JVM.
3. **Concurrency:** Redisson điều phối cache miss/refresh; transaction và conditional update mới bảo vệ tồn kho.
4. **Consistency:** generation UUID và Lua ngăn loader cũ publish cache sau invalidation.
5. **Overload:** stale response giảm request chờ; cold timeout trả 503 thay vì mở đường fallback DB không giới hạn.
6. **Validation:** đo riêng loader và view events; kiểm tra checkout với cache giá/tồn kho cố tình cũ; kiểm tra Redis outage/API failover trên fixture.
7. **Trade-offs:** stale data có giới hạn tuổi; cache-enabled catalog phụ thuộc Redis khi không có generation đáng tin; lease/eviction không đảm bảo exactly-once; chưa có HA đa máy (durable invalidation outbox đã được bổ sung ở mục 18 ngày 13/12/2026).

## 8. Những điều không nên tuyên bố

- Microservices, Kubernetes, multi-region, RabbitMQ/Kafka hoặc production HA nếu chưa triển khai.
- Exactly-once distributed locking, không thể oversell nhờ Redis cache lock, hoặc idempotency checkout bằng Redis.
- Chat/WebSocket đã hoạt động xuyên nhiều instance; hiện đang tạm tắt.
- Mọi integration test đều gọi provider thật; E2E hiện dùng external-provider fixtures.
- Toàn bộ backend là model OOP/typed, không còn Map, hoặc các test hiện tại bảo đảm không có lỗi production.
- Số test/throughput là kết quả của bản hiện tại nếu bằng chứng thuộc phiên bản trước.


Snapshot đã kiểm chứng hiện tại: artifact `6A259457A93ED74BB1B186F548F105DBA67D8616DE0339E1C7CFF347E498BDB7`, frontend `http://127.0.0.1:5175`, gateway `http://127.0.0.1:5003`; bản trước SWR được giữ tại `work/swr-rollback/miroir.jar`.


## 9. Bổ sung 09/12/2026 — burst 1.000 login

- Đã tạo tool burst HTTP tái sử dụng cho 1.000 tài khoản khách hàng riêng, kiểm tra login UI trước tải, BCrypt cost 12, client timeout 90s; tự dọn dữ liệu và không ghi password/JWT.
- Giữ nguyên cấu hình cụm hai API + một worker qua Nginx. Đo trên Mongo fixture local, không phải Atlas production.
- Kết quả: **179/1.000 thành công; 780 HTTP 502; 41 ECONNRESET; 82,1% thất bại**. Dispatch trong khoảng 78 ms; p95 của nhóm thành công khoảng 5,66s. Đây là kết quả phát hiện giới hạn, không phải một thành tích chịu tải thành công.
- CPU máy đạt 100%; log xác nhận upstream connect timeout với cấu hình 2s và no live upstreams. Backend health phục hồi sau burst, token phát hành vẫn dùng được. Chưa profile để xác định bottleneck sâu hơn và chưa tối ưu/tăng timeout trong bài này.
- 1.000 tài khoản test đã xóa, còn 0; frontend/backend được khởi động lại với Atlas sau bài đo.
- Bằng chứng: [LOGIN_LOAD_TEST.md](LOGIN_LOAD_TEST.md), [báo cáo JSON](../work/login-burst/2026-12-09T05-42-26-484Z-9006db33/report.json), [request log](../work/login-burst/2026-12-09T05-42-26-484Z-9006db33/requests.jsonl).

Câu mô tả có thể dùng nếu phù hợp vai trò thực tế:

> Built a reproducible 1,000-user login burst harness with per-request telemetry and process monitoring, identifying upstream connection timeouts under CPU saturation in a two-instance Spring Boot deployment.

Không ghi đã phục vụ thành công 1.000 login đồng thời hoặc suy ra giới hạn tối đa là 179 user. Chỉ thêm số cải thiện sau khi có bài tối ưu và kiểm chứng lại riêng.


Bổ sung phân tích 09/12/2026: kiểm tra read-only trên Atlas xác nhận `users` chưa có index email; query planner cho tìm email chọn LIMIT → COLLSCAN. Fixture của bài burst cũng không có index email. Đây là điểm cần tối ưu và kiểm chứng A/B, chưa được thay đổi index hay cấu hình Nginx. Bằng chứng: `work/login-index-audit.json`. CPU 100% và Nginx connect-timeout là quan sát, chưa phải profile chứng minh nguyên nhân duy nhất.


## 10. Bổ sung 09/12/2026 — đối chứng login A/B qua Nginx và trực tiếp API

- Xây dựng A/B harness dùng cùng một dataset 1.000 account và kiểm tra checksum dữ liệu, index, JAR, Nginx config, PID giữa các lượt.
- A: 1.000 login qua Nginx; B: 500 login trực tiếp mỗi API; chạy counterbalanced A1 → B1 → B2 → A2, cooldown 20s và deadline client 90s, giữ BCrypt cost 12.
- A1: 575/1.000 thành công, p95(success) 15.94s; B1: 1000/1.000 thành công, p95(success) 25.86s; B2: 1000/1.000 thành công, p95(success) 28.74s; A2: 219/1.000 thành công, p95(success) 6.66s.
- Hai lượt B đều đăng nhập đủ 1.000/1.000 trong deadline 90s, trong khi A có tổng 1206/2000 thất bại. Bằng chứng này đặt phần lỗi bổ sung ở đường Nginx/Docker Desktop → Windows host → API. Backend có thể xử lý dần đủ burst này khi đi trực tiếp, nhưng CPU vẫn bão hòa và latency còn cao. Chưa thể quy mọi lỗi cho riêng binary Nginx hoặc khẳng định đổi một timeout sẽ sửa được tất cả.
- Không áp dụng tối ưu, thêm index hoặc đổi timeout trong bài này. Không ghi đã tối ưu để toàn hệ thống qua Nginx phục vụ thành công 1.000 login, hoặc suy ra ngưỡng production từ fixture local.
- Log từng request không chứa credentials/JWT, OS/JVM resources, upstream logs và token checks được lưu; 1.000 account test đã dọn, còn 0.
- Bằng chứng: [LOGIN_AB_TEST.md](LOGIN_AB_TEST.md), [comparison.json](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/comparison.json).

Gợi ý câu description, chỉ dùng nếu phù hợp phần việc thực tế:

> Designed counterbalanced 1,000-user authentication A/B tests with identical data and runtime configuration, separating ingress-path failures from backend latency constraints using per-request telemetry, resource monitoring, and upstream logs.

Sau bài A/B đã khôi phục cụm Atlas: frontend 5175, gateway 5003, hai API và một worker; 9 kiểm tra frontend live đạt. Mongo fixture đã dừng, 1.000 account của lượt đo đã dọn hết. Không áp dụng tối ưu ứng dụng/index/timeout trong đợt này.


## 11. Bổ sung 09/12/2026 — kiểm chứng tuning Nginx

- Tăng proxy_connect_timeout từ 2s lên 5s và max_fails từ 1 lên 3; giữ fail_timeout=3s và backend/index/BCrypt cost 12.
- Xây dựng matched experiment 8 burst, cùng 1.000 account/checksum, hai lượt A và hai lượt B mỗi profile; kiểm tra JAR, PID, dữ liệu và index không đổi. Ghi raw HTTP/transport errors, CPU/JVM, upstream logs, recovery và token validation; tự dọn 1.000 account.
- Cấu hình mới đạt 733/2.000 login qua Nginx, so với 498/2.000 ở control cũ; chênh lệch 11.75 điểm phần trăm. Gọi trực tiếp hai API: old/B 2000/2.000, new/B 2000/2.000. Đọc cùng từng lượt lặp; hai lượt mỗi cấu hình chưa đủ để khẳng định cải thiện ổn định hoặc ý nghĩa thống kê.
- Bằng chứng: [LOGIN_NGINX_TUNING.md](LOGIN_NGINX_TUNING.md), [raw comparison](../work/login-nginx-tuning/2026-12-09T09-39-00-850Z-7ba56b1c/comparison.json). Pilot lỗi bước recovery được giữ riêng, không cộng vào kết quả đối chứng.
- Không ghi tuning đã giải quyết 1.000 login qua Nginx hoặc tăng capacity nếu vẫn có lỗi; chưa thay backend, thêm index, CPU profile hay đo production.

> Evaluated Nginx connection-timeout and passive-failover tuning through eight matched 1,000-login bursts, preserving backend and dataset checksums and recording ingress failures, backend latency, resource saturation, and recovery behavior.

Sau đo đã khôi phục Atlas gateway 5003/frontend 5175, health hai API và worker đạt, 9 kiểm tra UI/read-only API đạt; Nginx hiệu lực 5s/max_fails 3. Không đổi Java/JAR, database schema hoặc index.


## 12. Bổ sung 09/12/2026 — hai API và Nginx cùng Docker network

- Container hóa hai API bằng image Java 21.0.12.1 pin digest, dùng nguyên JAR/heap, chuyển upstream Nginx sang service DNS trên cùng Compose bridge; worker chạy riêng, chat vẫn tắt, không đổi API/schema/index.
- Thêm launcher/stop hỗ trợ topology Docker API, tách secrets khỏi image/log; giữ cổng gateway 5003 và cổng metrics/direct API 5101/5102.
- Đo 8 burst 1.000 login cùng cohort/checksum, đối chứng qua gateway với 500 request trực tiếp mỗi API; giữ BCrypt cost 12 và Nginx 5s/max_fails 3, ghi raw request, tài nguyên, upstream errors và recovery; dọn sạch 1.000 account fixture.
- Qua Nginx: native 1153/2.000 (57.65%), Docker cùng network 1918/2.000 (95.90%); chênh lệch 38.25 điểm phần trăm. Direct control: native 1999/2.000, Docker 2000/2.000. p95 thành công qua Nginx/Docker 28.14s. Đây là kết quả burst trên fixture development, chưa phải giới hạn production.
- [Báo cáo](LOGIN_DOCKER_NETWORK_AB.md), [log và comparison](../work/login-network-ab/2026-12-09T11-05-47-390Z-f34162ce/comparison.json). Native Windows so với Linux Docker thay cả OS/network; không suy kết quả thành production capacity hoặc riêng hiệu ứng Nginx.

> Containerized two Spring Boot API instances behind Nginx on a shared Docker network and evaluated ingress behavior through matched 1,000-login A/B bursts, preserving application artifacts, authentication settings, and dataset checksums.

- Hai lượt Docker qua Nginx không có HTTP 502/upstream connect timeout, còn 41 ECONNRESET mỗi lượt; chưa đạt 1.000/1.000 thành công và p95 còn 28,14s. Direct native có một EADDRINUSE từ load generator, không quy thành backend HTTP failure.
- 6 topology/failover checks, 9 live UI checks và 10 monitoring checks đạt; Atlas gateway 5003/frontend 5175 đã phục hồi bằng topology Docker, worker native riêng. Failover có thể chờ khoảng 5s; probe test dùng deadline 15s và giữ log lần đầu deadline 5s. Không chạy lại toàn bộ Java suite vì JAR không đổi.


Bổ sung lượt chạy lại 1.000 login ngày 09/12/2026 (2026-12-09T12-45-53-006Z-204b98cc): 959/1.000 thành công, 41 thất bại, p95(success) 31.78s, burst 32.18s; HTTP={"0":41,"200":959}, errors={"ECONNRESET":41}. Giữ nguyên JAR/config Docker, chưa thêm rate limit. Fixture local, không suy thành production capacity. Đã dọn 1.000 account. [Báo cáo](LOGIN_REPEAT.md), [log](../work/login-repeat/2026-12-09T12-45-53-006Z-204b98cc/comparison.json).


Bổ sung lượt chạy lại 1.000 login ngày 09/12/2026 (2026-12-09T12-49-49-210Z-cea8ca37): 959/1.000 thành công, 41 thất bại, p95(success) 29.47s, burst 29.81s; HTTP={"0":41,"200":959}, errors={"ECONNRESET":41}. Giữ nguyên JAR/config Docker, chưa thêm rate limit. Fixture local, không suy thành production capacity. Đã dọn 1.000 account. [Báo cáo](LOGIN_REPEAT.md), [log](../work/login-repeat/2026-12-09T12-49-49-210Z-cea8ca37/comparison.json).

Lượt fixture chạy song song giữ Atlas/frontend hoạt động; sau tải 9 UI checks đạt. Đã dọn account load và dừng fixture. Chưa triển khai rate limit.


Bổ sung lượt chạy lại 1.000 login ngày 09/12/2026 (2026-12-09T12-55-06-785Z-548a90e7): 959/1.000 thành công, 41 thất bại, p95(success) 30.94s, burst 31.38s; HTTP={"0":41,"200":959}, errors={"ECONNRESET":41}. Giữ nguyên JAR/config Docker, chưa thêm rate limit. Fixture local, không suy thành production capacity. Đã dọn 1.000 account. [Báo cáo](LOGIN_REPEAT.md), [log](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/comparison.json).


Bổ sung kiểm chứng Grafana cho 1.000 login (2026-12-09T12-55-06-785Z-548a90e7): 959/1.000 thành công, 41 ECONNRESET, không 502/upstream timeout, p95 client 30.94s. Xác nhận Prometheus scrape đúng API 5101/5102 trước/sau tải và lưu 971 login (959 burst + 12 warmup); render dashboard có route login và lưu ảnh/bằng chứng. Phân biệt lỗi client với API HTTP 5xx và số liệu throughput được làm mượt. [Báo cáo](LOGIN_GRAFANA_OBSERVED.md), [log](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/observation.json). Không suy thành production capacity.


## 13. Bổ sung 09/12/2026 — rate limit login và OTP toàn cụm

- Thêm Nginx per-IP throttling cho ba route login và reset request/verify/confirm, trả JSON 429/Retry-After/CORS; không tin X-Forwarded-For do client tự gửi.
- Thêm Redis Lua token buckets kiểm tra và tiêu quota email + tổng luồng nguyên tử giữa hai API, dùng Redis TIME, TTL và HMAC subject keys. Quota email login dùng chung giữa role probes; verify/confirm OTP dùng chung budget.
- Redis auth 6381 riêng với noeviction, không để catalog allkeys-lru đẩy mất counter. Khi Redis lỗi, auth trả retryable 503 trước MongoDB/BCrypt/mail; không chặn catalog hoặc JWT đang dùng. Restart Redis hiện reset quota; chưa có HA/persistence cho counter.
- Giữ nguyên API/command/success envelope, MongoDB/schema, JWT/BCrypt và luồng OTP cooldown/expiry/one-use. Frontend-java dừng role probing khi 429/server/network error, hiện đúng retry và giữ validation messages; frontend gốc không sửa.
- Kiểm chứng: 2.178 Java tests (0 failure/error/skipped), architecture 746 files, 12 cross-instance HTTP checks, 4 browser response-fixture checks, 10 frontend helper assertions; frontend build đạt.
- Burst fixture 200: 179 Nginx 429 + 1 Redis/backend 429 + 20 credential 401. Đây là admission control cho email không tồn tại, không phải 200 login thành công hay bằng chứng tăng capacity. 40 attempt một email qua hai API: 15 credential 401 + 25 quota 429.
- Đã triển khai lên cụm localhost 5003 với Atlas; xác nhận valid login/me qua gateway và từng API, 9 live UI checks và 10 monitoring checks đạt. OTP full-flow dùng mailbox fixture, không báo đã gọi provider email thật trong test này.
- Không chạy thêm load vào Atlas khi kiểm chứng tính năng; dọn account/OTP fixture và giữ rollback JAR cũ. [Tài liệu](AUTH_RATE_LIMIT.md), [bằng chứng](../work/auth-rate-validation/validation.json).

> Implemented two-layer authentication throttling with Nginx per-IP limits and atomic Redis token buckets shared across two Spring Boot API instances, preserving OTP recovery and returning consistent retryable error responses.


## 14. Bổ sung 09/12/2026 — giữ nguyên message lỗi xác thực trên frontend

- Gom role probing vào helper dùng chung, chỉ tiếp tục khi 401/403, giữ error/message gốc và không tạo lại Invalid email or password sau lỗi khác. Giữ thứ tự và điều hướng đăng nhập hiện tại.
- Ưu tiên message chuẩn ngoài cùng của envelope, tránh result.message ghi đè; 429/503 và lỗi mạng hiển thị đúng, Retry-After ở dòng riêng, giữ validation client và response shape thành công/legacy. Đồng bộ các trang auth và OTP modal trong frontend-java.
- 33 logic checks, 22 browser response-fixture cases, 1 live demo login qua Nginx 5003, 4 OTP/rate browser regressions, 11 helper assertions và 9 live frontend checks đạt; frontend build đạt. Không sửa Java/JAR, quota hay database. [Tài liệu](AUTH_MESSAGE_HANDLING.md), [bằng chứng](../work/auth-message-validation/validation.json).

## 15. Bổ sung 09/12/2026 — bỏ hạn mức tổng login, giữ chống spam IP/email (task 1)

- Thay chính sách login từ hai Redis buckets sang một bucket email dùng chung giữa hai API; bỏ ngưỡng tổng 20 request/s và không đọc cấu hình LOGIN_GLOBAL cũ. Key global tồn dư không ảnh hưởng admission; không dùng một ngưỡng rất lớn để giả lập việc tắt.
- Giữ Nginx per-IP, Redis Lua nguyên tử/Redis TIME, HMAC key, TTL/refill, metric admission, log gateway, lỗi 429/Retry-After và fail-closed 503 khi Redis không khả dụng. Giữ nguyên cả global và subject quota của OTP/quên mật khẩu.
- Redis thật: 6 tests đạt, bao gồm hai client cùng quota email, 100 subject login khác nhau không bị global quota, key global cũ sai kiểu bị bỏ qua, TTL/refill và lỗi Redis; OTP vẫn bảo toàn giới hạn tổng nguyên tử.
- HTTP fixture: 100 email login khác nhau qua hai API đều được vào xác thực và trả 401 do tài khoản không tồn tại, không có Redis 429; 40 attempt cùng email vẫn chỉ 15 credential 401 và 25 quota 429. Burst Nginx giữ chặn theo IP; OTP cooldown/one-use và Redis outage/recovery đạt. Các request 401/429 không được tính là đăng nhập thành công hoặc bằng chứng công suất hệ thống.
- Bộ Maven verify tổng thể: 2.179 tests, 0 failure/error/skipped. Bằng chứng chi tiết tại [thư mục validation](../work/login-selected-validation/) và [cơ chế rate limit](AUTH_RATE_LIMIT.md). Giữ bản JAR/metadata rollback; không chạy thêm 1.000 login vào Atlas để kiểm chứng thay đổi này.
- Đã cập nhật cụm localhost Nginx 5003 và hai API 5101/5102; giữ một worker 5103. Metrics, log và monitoring tiếp tục hoạt động; bucket global login không còn được tạo. Thay đổi luồng giao diện đăng nhập được ghi ở tài liệu chức năng riêng, không đưa vào nội dung CV này.

> Refined authentication throttling across two Spring Boot instances by removing the shared global login cap while retaining Nginx IP protection and atomic Redis email quotas, preserving OTP safeguards and retryable error contracts.


## 16. Bổ sung 10/12/2026 — Circuit Breaker cho AI bằng Resilience4j

- Tích hợp Resilience4j core/Micrometer 2.4.0 bằng programmatic decoration tại infrastructure; domain/application không phụ thuộc thư viện. Tách bốn circuit: Gemini generation, Gemini embedding, PiAPI create và PiAPI status; registry riêng trong từng API/worker.
- Ghi nhận HTTP failures/slow calls trước retry và fallback; OPEN ngừng outbound, HALF_OPEN giới hạn probe để tự phục hồi. Giữ timeout và retry có sẵn, không thêm tầng retry; không coi 4xx/quota 429 hoặc task async failed là outage HTTP.
- Giữ API, schema MongoDB và nghiệp vụ. Gemini OPEN trả retryable 503 theo envelope cũ; retrieval có thể dùng catalog fallback. PiAPI status OPEN giữ pending, không làm task thất bại hoặc settle billing giả; create OPEN trả 503 trước khi tạo task.
- Xuất Micrometer metrics và log transition không chứa key/prompt/email/task ID; thêm dashboard AI Circuit Breakers theo instance/operation. Có cấu hình env và công tắc tắt circuit phục vụ vận hành.
- Kiểm chứng: 2.196 Java tests, 0 failure/error/skipped, gồm 17 test mới; architecture 749 Java files đạt. Server HTTP localhost kiểm tra timeout/503 thật, OPEN chặn outbound, HALF_OPEN phục hồi/mở lại, probe concurrency, isolation và response contract. Không dùng provider có phí cho test lỗi.
- Đã triển khai trên Nginx 5003 → hai API 5101/5102 và worker 5103; 5 live circuit/metrics checks, 9 live frontend checks và 10 monitoring checks đạt. Grafana đã provision dashboard mới; tests lỗi/phục hồi dùng HTTP fixture, không gọi AI có phí.
- Giới hạn: circuit không thay Bulkhead/timeout, không hủy in-flight call và không cung cấp idempotency cho provider. Giữ chính sách retry POST PiAPI cũ; không tuyên bố exactly-once. Xem [tài liệu](AI_CIRCUIT_BREAKERS.md) và [bằng chứng](../work/ai-circuit-validation/validation.json).

> Implemented isolated Resilience4j circuit breakers for Gemini generation/embeddings and PiAPI task operations across two Spring Boot APIs and a worker, preserving asynchronous task semantics and exposing per-instance Micrometer/Grafana observability; validated with HTTP fault-injection and recovery tests.

## 17. Bổ sung 10/12/2026 — phân tích ảnh sản phẩm và multimodal retrieval

- Thêm pipeline chạy nền trên worker Java hiện có: lưu sản phẩm và job MongoDB trong transaction, API không chờ AI. Job có claim/renew lease, token fencing, image version và pipeline/model; đổi/xóa ảnh loại kết quả cũ, retry riêng từng nhánh, giữ kết quả đã thành công. Không thêm RabbitMQ hoặc service AI riêng.
- Gemini phân tích ảnh thành gợi ý có kiểu; giao diện frontend-java cho shop chỉnh sửa, chọn từng trường rồi áp dụng/bỏ qua. Kiểm tra quyền sở hữu và updatedAt trước khi ghi; dùng lại validation sản phẩm, invalidation cache và text-embedding jobs. Không tự sửa giá, tồn kho, size, số đo, chất liệu hay thương hiệu. Ảnh mơ hồ cần shop chọn/cắt ảnh rõ sản phẩm.
- Tạo image embedding từ bytes ảnh chuẩn hóa, không từ caption; lưu riêng với text embedding và provenance model/dimensions/hash/version. Model phân tích gemini-3.5-flash-lite đã được gọi thật; vector ảnh và query dùng gemini-embedding-2/768 chiều. Bounded image download, host allowlist, không redirect và giới hạn byte/pixel.
- Tích hợp Atlas image-vector candidates vào stylist qua RRF, giữ điều kiện shop/gói Growth/publication/giá/gender/availability/variant stock và rerank hiện có. Giữ checkout đọc giá/tồn kho từ DB. Tách thêm hai Resilience4j circuits cho image analysis/image embedding; registry có sáu operations với metrics theo instance.
- Atlas Free đã đạt giới hạn số search index: mở rộng index sản phẩm hiện có bằng path imageEmbedding và các filter cần thiết, giữ nguyên path text embedding 3072 chiều và toàn bộ filter cũ. Index READY/queryable, có backup definition và provisioning script additive/idempotent. Không dùng chung vector giữa model hoặc số chiều khác nhau.
- Kiểm chứng: **2.210 Java tests**, 0 failure/error/skipped (14 tests bổ sung); architecture 761 Java files và frontend production build đạt. 7 E2E cases dùng Spring worker + Mongo local + fake Gemini HTTP + Chrome thật: duyệt UI, retry một nhánh, chống stale/foreign owner/field trái phép, dedupe, đổi ảnh và ảnh mơ hồ. Fixture DB được dọn.
- Smoke thật: tải một ảnh Cloudinary, structured analysis, image embedding 768 chiều, text-query embedding cùng model và Atlas tìm lại mẫu vector tạm đều đạt; mẫu tạm đã xóa. Đây là kiểm chứng tích hợp, chưa phải đánh giá chất lượng thuộc tính/tìm kiếm trên tập thời trang lớn.
- Đã cập nhật Nginx 5003 → API 5101/5102 và worker 5103, frontend-java 5175; có bản JAR/metadata rollback. 9 live frontend checks, 6 login/topology checks, 5 circuit checks và 10 monitoring checks đạt; giữ chat tắt. Không chạy backfill toàn catalog hoặc thêm load test vào Atlas.
- Còn bước sau: đo chất lượng trên tập ảnh đa dạng, chọn retention cho lịch sử job, UI vùng chọn và tìm bằng ảnh tham khảo của người mua. Xem [thiết kế và sử dụng](PRODUCT_IMAGE_AI.md), [bằng chứng](../work/product-image-validation/validation.json).

> Built an asynchronous product-image enrichment pipeline with durable MongoDB jobs, lease/version fencing, selective merchant approval, and independent retries; integrated native image embeddings with Atlas Vector Search and RRF-based hybrid retrieval while preserving commerce rules, with local E2E fault testing and a live Gemini/Atlas integration smoke test.

## 18. Bổ sung 13/12/2026 — Transactional Outbox bền vững cho Catalog Cache Invalidation

- Bổ sung cơ chế **Transactional Outbox** trên MongoDB (`catalog_cache_outbox`) để loại bỏ khoảng hở mất invalidation khi API commit thành công vào MongoDB nhưng sập trước khi xoay Redis generation hoặc khi Redis tạm gián đoạn. Không thêm RabbitMQ/Kafka.
- Tách sạch theo kiến trúc DDD 5 module: `CatalogCacheOutboxPort`, `CatalogCacheInvalidator` và `ProcessCatalogCacheOutboxUseCase` ở `miroir-application`; `MongoCatalogCacheOutbox` (dùng chung `MongoTemplate` để tự động tham gia cùng `@Transactional("mongoTransactionManager")`) và `RedisCatalogReadCache.invalidateNow()` ở `miroir-infrastructure`; wire cấu hình tại `CatalogCacheConfig`, `WorkerSchedule` và `tools/start-distributed.ps1`.
- Gắn ghi outbox nguyên tử trong cùng transaction tại 9 Mongo repositories đại diện cho các luồng ghi ảnh hưởng public catalog (`products`, `inventory`, `orders`, `shops`, `shop_owners`/subscription/invoice suspension/account closure, `product_reviews`).
- Giữ `CatalogCacheInvalidationListener` làm fast-path (xoay generation ngay khi API/Redis bình thường) và chạy `WorkerSchedule.catalogCacheOutbox` làm safety-net: claim theo lô tối đa 100 bản ghi bằng `updateMulti` nguyên tử kèm `workerToken` + `workerLeaseUntil` (60s), **gom cả lô thành 1 lần xoay generation UUID** qua `invalidateNow()`, hoàn tất có token/lease fencing, và backoff lũy thừa (`2s..60s`) khi Redis lỗi.
- Worker cố ý không mở `@Transactional` để không kích hoạt lại `commitTransaction` trên `CatalogCacheInvalidationListener` (tránh vòng lặp invalidation). Bổ sung hỗ trợ `expireAfterSeconds` trong `MongoStore.ensureIndexes` cùng 5 index cho `catalog_cache_outbox` (gồm TTL 7 ngày trên `completedAt` để tự dọn lịch sử).
- Kiểm chứng (13/12/2026): `tools/verify-architecture.ps1` đạt **765 file Java**; `./mvnw.cmd -B verify` **BUILD SUCCESS** với **2.216 tests** (2.108 chạy đạt, 0 failure/error; 108 Mongo/Redis integration tests bị skip do Docker Desktop/Mongo fixture chưa khởi động). Trong đó 5/5 unit tests mới (`CatalogCacheOutboxTest`) đạt (batch coalescing 5 nguồn → 1 rotation, crash recovery sau commit, Redis outage + exponential backoff + recovery, expired lease + stale worker fencing, `invalidateNow()` cooldown). Đã viết sẵn `CatalogCacheOutboxMongoTest` (commit/rollback transaction, multi-worker disjoint claim, lease fencing, no-listener-loop, TTL index) — cần chạy lại với `MIROIR_TEST_MONGO_URI` khi bật Docker trước khi công bố đã kiểm chứng trên Mongo replica set/cụm live.
- Giới hạn: chỉ phủ các đường ghi đi qua ứng dụng Java (không bắt writer bên ngoài); khi API sập trước listener vẫn có độ trễ tối đa theo chu kỳ worker (mặc định 1s) và tính sẵn sàng của Redis. Xem [CATALOG_CACHE_OUTBOX.md](CATALOG_CACHE_OUTBOX.md).

> Implemented a MongoDB-backed transactional outbox for Redis catalog cache invalidation across product, inventory, order, shop, subscription, and review writes, pairing low-latency commit listeners with a lease-fenced batch-coalescing worker, exponential backoff on Redis outages, and TTL retention without adding an external message broker.
