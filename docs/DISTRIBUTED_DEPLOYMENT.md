# Miroir — hai API, một worker và Nginx

Triển khai ngày 08/12/2026, cập nhật Docker API ngày 09/12/2026. Giữ monolith nhiều module và cùng JAR; không tách microservice, không thêm RabbitMQ. Hai JVM API và Nginx chạy cùng Docker Compose network; worker vẫn là JVM native Windows, Redis qua Docker Desktop và MongoDB Atlas dùng chung. Đây là nhiều tiến trình trên một máy, chưa phải ba máy vật lý hay cấu hình HA cho database/broker.

```text
frontend-java :5175
        ↓
Nginx :5003
  ├── api-1 :5101 ─┬─ MongoDB Atlas hiện có
  └── api-2 :5102 ─┼─ Redis chung :6380
                  │
worker-1 :5103 ────┘
```

## Chạy và dừng

Từ `miroir-java` sau khi Docker Desktop sẵn sàng:

```powershell
./mvnw.cmd -B package -DskipTests
./tools/start-distributed.ps1 -DockerApi
```

Launcher dùng cấu hình provider/JWT/MongoDB của `../miroir/backend/.env`, không ghi chúng vào báo cáo. Overlay `deploy/distributed/compose.docker-api.yml` dùng Temurin 21.0.12.1 pin digest, heap 64–512 MB như native; mỗi API có giới hạn container 1 GiB, không đặt CPU quota. Env file cho API tại `work/distributed/docker-api.env` được gitignore; không đưa secrets vào image. Hai API có `WORKERS_ENABLED=false`; worker có `WORKERS_ENABLED=true`. Cả ba tắt index initialization, bật cache, tắt chat/Socket.IO và bật chế độ job AI bên ngoài API. Worker dùng scheduler pool 4. Bỏ `-DockerApi` để chạy topology native cũ dùng đối chứng. Fixture: `./tools/start-distributed.ps1 -Fixture -DockerApi`, chỉ được dùng DB fixture đã xác thực tại localhost:27029; API Docker đổi hostname URI sang host.docker.internal và giữ database/directConnection. Không chạy bài tải trên Atlas.

Frontend chỉ chỉnh trong bản sao `miroir/frontend-java`:

```powershell
$env:VITE_API_BASE_URL='http://127.0.0.1:5003/api'
$env:VITE_CHAT_ENABLED='false'
npm run dev -- --host 127.0.0.1 --port 5175 --strictPort
```

`frontend-java/.env.local` đã đặt `VITE_CHAT_ENABLED=false`. Frontend gốc `miroir/frontend` không bị chỉnh. Các route tin nhắn hiển thị trạng thái tạm tắt; không mở Socket.IO hoặc gọi API đếm tin chưa đọc. Chat HTTP bị chặn tại backend; `/socket.io` bị chặn tại gateway. Dữ liệu hội thoại cũ được giữ nguyên.

```powershell
./tools/stop-distributed.ps1
# Khởi động lại đúng một tiến trình đã dừng:
./tools/start-distributed.ps1 -DockerApi -OnlyInstance api-1
```

Không chạy launcher một instance cũ trên cổng 5003 khi gateway đang chạy. Metadata PID/container/hash/cổng/composeFiles: `work/distributed-processes.json`; API logs xem bằng `docker compose -f deploy/distributed/compose.yml -f deploy/distributed/compose.docker-api.yml logs api-1 api-2`, worker log tại `work/distributed/worker-1.log`. Các JVM dùng chung bản JAR trong `work/distributed/miroir.jar`; dừng cả cụm trước khi thay JAR. API publish localhost 5101/5102 cho monitoring/direct access; worker native 5103. Khi chuyển sang server thật phải giới hạn truy cập nội bộ và quản lý secrets phù hợp.

## Điều hướng và API

Nginx phân phối round-robin chỉ vào API 1/2, giữ nguyên URI `/api/...`, JSON `success/message/code/result` và upload tối đa 50 MB tổng request như Spring. Header `X-Instance-Id` nhận diện JVM và được expose qua CORS. Nginx ghi đè forwarded client IP và Spring đọc forwarded headers. Không có sticky session; JWT cùng secret, dữ liệu account/cart/order cùng MongoDB.

Gateway dùng passive failover, `proxy_connect_timeout=5s`, `max_fails=3`, `fail_timeout=3s` (cập nhật 09/12/2026). GET có thể chuyển upstream khi kết nối lỗi; không bật `non_idempotent`, không tự phát lại một checkout POST đã gửi. Request đang chạy tại process chết vẫn có thể thất bại. Bản Docker dùng `nginx.docker-api.conf`: upstream `api-1:5101` và `api-2:5102` phân giải qua Docker DNS, không đi qua Windows host. Bản native giữ `nginx.conf` với host.docker.internal để đối chứng. Timeout tuning: [LOGIN_NGINX_TUNING.md](LOGIN_NGINX_TUNING.md); đối chứng network: [LOGIN_DOCKER_NETWORK_AB.md](LOGIN_DOCKER_NETWORK_AB.md).

Worker không nằm trong upstream và chặn `/api/*`; `/actuator/health` dùng để kiểm tra process, metrics vẫn yêu cầu token. Gateway không publish `/actuator`; Prometheus đọc trực tiếp hai API (job `miroir-api`) và worker (job `miroir-worker`). Grafana giữ datasource/dashboard hiện có, instance là 5101/5102 thay vì gateway 5003.

## Cache dùng chung, độ hot riêng

`RedisCatalogReadCache` bỏ UUID của tiến trình trong namespace. Namespace ổn định theo DB và schema `v4`:

```text
miroir:catalog:<database>:v4:generation
miroir:catalog:<database>:v4:data:<generation-token>:<resource/query-hash>
```

Generation là token phiên bản chung trong Redis. Mỗi invalidation đặt token UUID mới; không dùng số đếm có thể reset về 0 khi key bị eviction. Nếu generation key mất vì allkeys-lru hoặc Redis restart, `SET NX` khởi tạo token ngẫu nhiên mới, tránh phục hồi payload thuộc thế hệ cũ. Key generation không có TTL; payload có soft TTL 30 giây + jitter, hard TTL thêm stale window 60 giây.

Luồng đọc: tăng counter RAM nếu là chi tiết sản phẩm → Redis fresh hit; stale đúng generation thì trả ngay và refresh nền; miss thì chờ khóa có giới hạn, hết chờ vẫn miss trả 503. Chỉ owner mới gọi loader MongoDB; Lua kiểm tra owner/generation trước khi lưu. Key ghi luôn dùng generation lấy lúc bắt đầu, nên loader cũ không điền vào namespace mới. Đã bỏ single-flight; mỗi request miss tự tham gia Redisson RLock, phối hợp theo key/generation trong cùng JVM và giữa các JVM. Xem [REDIS_CACHE_LOCK.md](REDIS_CACHE_LOCK.md) về lease, double-check, Lua kiểm tra chủ sở hữu và fallback có giới hạn chờ. Khóa này không bảo vệ tồn kho.

Counter Caffeine riêng từng API: 3 lượt/60 giây, tối đa 10.000 ID. Payload chi tiết tối đa 64 KB, danh sách tối đa 1 MB, dùng chung Redis 64 MB allkeys-lru. API 2 có thể đọc payload API 1 đã lưu dù counter của API 2 chưa đủ hot. Counter không phải analytics; từng request chi tiết thành công vẫn ghi `shop_events` riêng, kể cả cache hit hoặc dùng lại cache sau khi lấy khóa.

Listener Mongo của cả API lẫn worker xoay generation khi có ghi liên quan và commit thành công, nên API 1 sửa sản phẩm thì API 2 bỏ namespace cũ. Giữ phạm vi invalidation toàn catalog như trước. Redis lỗi thì catalog cache-enabled trả 503 thay vì fallback DB; instance ghi giữ cờ invalidation pending và xoay generation khi kết nối lại. Không ghi payload cache khi không lấy được generation đáng tin cậy.

Mongo commit và Redis invalidation không phải một transaction: nếu tiến trình chết sau commit hoặc Redis lỗi kéo dài, instance khác có thể thấy payload cũ đến hard TTL nếu invalidation chưa được ghi nhận. Writer bên ngoài các MongoClient của cụm cũng chỉ được phản ánh sau TTL. Chưa có Mongo change stream/outbox invalidation bền vững. Request đang chạy vẫn có thể trả snapshot vừa đọc; không cam kết cache nhất quán mạnh.

## Checkout và worker

Checkout vẫn đọc giá và cập nhật tồn kho có điều kiện trong transaction MongoDB, giữ unique/idempotency trên DB. Không dùng payload Redis làm nguồn quyết định mua hàng. Đã kiểm thử hai JVM mua món cuối và gửi cùng idempotency key: không bán vượt, không tạo hai đơn hoặc trừ hai lần.

`WorkerSchedule` chỉ hoạt động trong worker: hết hạn đơn, billing reconciliation, xóa media, báo cáo chiến lược và job AI catalog. Các API vẫn thực hiện các nghiệp vụ đồng bộ cần trả kết quả ngay; import Excel giữ hành vi đồng bộ hiện tại, tạo PiAPI task vẫn trả provider task ID như trước.

Job AI mới lưu `executionMode=worker` và snapshot `productIds` vào collection `ai_update_jobs` hiện có trước khi trả job ID. API không gọi executor khi bật `CATALOG_JOBS_EXTERNAL`. Worker claim bằng Mongo `findAndModify` nguyên tử, lease 10 phút và token sở hữu; gia hạn trước mỗi sản phẩm và sau khi provider trả kết quả. Worker khác không renew bằng token cũ sau khi lease đã được nhận lại. Worker restart có thể nhận job processing sau khi lease hết hạn. Metadata worker được loại khỏi DTO để giữ API cũ.

Chỉ job đánh dấu worker mới được nhận; job legacy không có snapshot không bị tự ý chạy lại để tránh gọi provider tính phí ngoài ý muốn. Job/provider có thể thất bại và lưu lỗi như trước; không cam kết exactly-once cho lời gọi AI. Một worker không phải worker HA; job chỉ tiếp tục khi worker hoạt động trở lại. Các job bảo trì lưu trạng thái/claim trong DB hiện có; không thêm message broker.

`RequestRateLimits` hiện vẫn là bộ giới hạn theo từng JVM như code cũ; chưa phải quota toàn cụm. Không đưa counter hot sang Redis hoặc tự thay chính sách RateLimiter trong đợt này.

## Kiểm thử và bằng chứng

Các số Maven/architecture/E2E/SWR trong bảng dưới thuộc đợt kiểm chứng topology native trước khi container hóa API, với cùng JAR. Bài mới cho Docker network được ghi riêng tại [LOGIN_DOCKER_NETWORK_AB.md](LOGIN_DOCKER_NETWORK_AB.md): 8 burst login đối chứng, kiểm tra topology/failover và kiểm tra lại live UI/monitoring. Không coi bảng lịch sử là đã chạy lại toàn bộ trên Docker.

| Kiểm tra hoàn tất | Kết quả |
| --- | --- |
| Maven verify | 2.170 test, 0 failure/error/skipped |
| Architecture | 742 file Java đạt |
| Browser E2E qua Nginx | 34 bước đạt; gồm 2 kiểm tra chat bị tắt |
| Đối chiếu dữ liệu E2E | 4 kiểm tra đạt |
| Liên instance / outage / failover | 16 kiểm tra HTTP đạt; 124 request chi tiết thành công = 124 lượt xem |
| Frontend thật 5175 → Nginx/Atlas | 9 kiểm tra đạt |
| Monitoring/security | 10 kiểm tra đạt |
| Live shared cache và load balancing | Payload API 1/2 bằng nhau, API 2 tăng cache hit, gateway đi cả hai API |
| Prometheus | Cả hai API và worker đều UP |
| Job AI legacy đang pending/processing trên Atlas | 0; chỉ đọc kiểm tra, không sửa job cũ |

Artifact đang chạy: `6A259457A93ED74BB1B186F548F105DBA67D8616DE0339E1C7CFF347E498BDB7`. Bản JAR một instance trước đó vẫn được giữ ở `work/live-runtime/miroir.jar`. Báo cáo đợt đầu là `work/distributed-validation.json`; đợt bổ sung lock là `work/cache-lock-validation.json`; đợt Redisson là `work/redisson-validation.json`; kết quả hiện tại sau thêm SWR và cold-timeout 503 là `work/swr-validation.json`. Bản rollback trước SWR ở `work/swr-rollback/miroir.jar`. Bản rollback trước Redisson ở `work/redisson-rollback/miroir.jar`. Đã dọn process provider/frontend fixture và dừng Mongo test container; giữ cụm thật, frontend 5175, Redis và monitoring.

- `work/distributed-java-verify.log`: Maven verify; số test tổng hợp ở `work/distributed-validation.json`.
- `work/distributed-browser-e2e.log`: 34 bước UI qua Nginx + 4 kiểm tra dữ liệu. Hai bài chat kiểm tra trạng thái bị tắt, không báo chat hoạt động.
- `work/cache-lock-http-validation.json`: 13 tình huống liên instance, counter độc lập, generation chung, analytics đầy đủ, checkout tranh chấp, worker restart, Redis outage và API failover.
- `SharedCatalogGenerationTest`: chống dùng payload cũ khi generation key bị eviction, hot counter riêng và invalidation khi loader JVM khác đang chạy.
- `MongoAiUpdateWorkTest`: claim đồng thời chỉ một worker và chặn token lease hết hạn trên Mongo replica set local.

Fixture dùng Mongo localhost:27029, gateway 5001 và provider mock 5020. Không dùng Atlas để thử hết hàng, tạo đơn hoặc tắt Redis; test từ chối database không phải fixture local. Mock chỉ trả embedding thành công cho sản phẩm `cluster-*`; các tình huống RAG fallback cũ vẫn trả 429 như trước. Bài kiểm tra live sau triển khai chỉ đọc catalog/ghi lượt xem thông thường, không tạo đơn hay gọi provider tính phí bằng công cụ test.

```powershell
./tools/start-distributed.ps1 -Fixture
# Khởi động provider mock và frontend fixture 5174 trước khi chạy UI.
$env:MIROIR_CHAT_DISABLED='true'
node tools/browser/run-all.cjs
node tools/verify-distributed.cjs
```

Mô hình chưa có HA cho Nginx/Redis/MongoDB, chưa triển khai trên hai máy riêng và chưa đo lại công suất toàn cụm. Không suy ra thông lượng gấp đôi từ kết quả một instance trước đây.

Kiểm tra riêng topology mới (fixture local, không chạy song song với bài load):

```powershell
./tools/start-distributed.ps1 -Fixture -DockerApi
node tools/verify-docker-api-topology.cjs
```

Script này kiểm tra network, JAR/version, round robin, catalog/auth contract và dừng/khởi động lại API 1. Không gọi provider. Bài `verify-distributed.cjs` lịch sử ở trên vẫn dùng native fixture, gồm provider mock và quản lý PID Windows.
