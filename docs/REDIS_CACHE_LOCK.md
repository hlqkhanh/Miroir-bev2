# Redis catalog cache: stale-while-revalidate và distributed lock

Cập nhật 08/12/2026. Adapter `RedisCatalogReadCache` dùng Redis payload/generation chung và Redisson 4.8.0 RLock. Không có single-flight/Future trong JVM. Counter hot Caffeine vẫn riêng từng instance.

## Chính sách hiện tại

| Trạng thái cache | Xử lý |
| --- | --- |
| Còn mới và đúng generation | Trả projection ngay |
| Hết soft TTL, chưa hết hard TTL, đúng generation | Trả bản cũ ngay; lên lịch refresh nền có giới hạn |
| Không có payload hợp lệ | Chờ khóa tối đa 2 giây; lấy được mới được đọc DB |
| Hết thời gian chờ, đọc lại vẫn không có cache | HTTP 503, JSON chuẩn và `Retry-After: 1`; không fallback DB |
| Redis lỗi hoặc không xác minh được generation | HTTP 503; không đọc DB để tránh cache outage đẩy tải xuống MongoDB |
| Generation đổi | Không sử dụng payload generation cũ, dù chưa hết hard TTL |

Cơ chế này áp dụng cho các projection catalog đã cache: list/search/filter/page sản phẩm, chi tiết sản phẩm hot, outfits và shop công khai. Không cache cart/checkout/admin/token. Cache disabled vẫn gọi loader trực tiếp như trước; bypass cho key vượt giới hạn giữ hành vi trước đây.

## Soft/hard expiry và định dạng

`CATALOG_CACHE_TTL_SECONDS` là soft TTL (mặc định 30 giây), cộng jitter dưới 10%. `CATALOG_CACHE_STALE_SECONDS` là khoảng cho phép dùng bản cũ thêm (mặc định 60 giây). Hard TTL Redis bằng soft TTL đã cộng jitter + stale window: mặc định khoảng 90–93 giây. Đây là tuổi tính từ lần publish thành công gần nhất, không phải 90 giây cộng thêm sau soft expiry.

Thời điểm soft expiry được tính bằng `TIME` của Redis trong script publish. Script đọc cũng dùng Redis `TIME`, tránh các JVM có đồng hồ lệch nhau tự phân loại fresh/stale khác nhau.

Giá trị nội bộ gồm `freshUntilEpochMillis`, dấu xuống dòng và JSON payload. Lua READ kiểm tra generation, lấy payload và phân loại fresh/stale trong một thao tác nguyên tử. Hard expiry dựa trên TTL key Redis; đọc cache và refresh lỗi không kéo dài TTL. Metadata chỉ nằm trong Redis, không xuất hiện trong JSON API.

Đổi schema sang `v4` vì `v3` lưu JSON thuần, không có soft expiry:

```text
miroir:catalog:<db>:v4:generation
miroir:catalog:<db>:v4:data:<generation>:<hash>
miroir:catalog:<db>:v4:lock:<generation>:<hash>
```

Không FLUSHDB/KEYS trong runtime. Payload v3 cũ tự hết TTL; metadata generation v3 có thể còn lại nhưng không được đọc. Không chạy trộn hai schema lâu dài vì chúng không chung namespace invalidation. Khi triển khai đã dừng cụm cũ rồi khởi động đồng bộ ba JVM.

## Request khi có bản cũ

```text
Request → counter hot riêng nếu là detail
    → Lua READ: đúng generation, soft-expired nhưng chưa hard-expired
    → submit tác vụ vào executor nền có giới hạn
    → trả bản cũ → controller ghi lượt xem riêng

Tác vụ nền:
    kiểm tra generation
    → RLock.tryLock(0, lease): không chờ
    → chưa lấy được: kết thúc, không đọc DB
    → lấy được: kiểm tra lại generation + payload
          ├── đã fresh: kết thúc
          └── vẫn stale/miss: gọi loader, xét admission/size
                → Lua kiểm tra owner + generation rồi publish
    → finally unlock trên chính thread đã lấy khóa
```

Mỗi JVM mặc định có 2 thread refresh và queue tối đa 32 task. Queue đầy thì bỏ tác vụ refresh mới và tăng metric; request vẫn được trả bản cũ còn hợp lệ. Task nằm trong RAM có thể mất khi API restart; request sau tự kích hoạt refresh lại. Đây là refresh cache ngắn hạn ở API, không chuyển các job nghiệp vụ từ worker về API và không phải một durable job queue.

Tác vụ nền chỉ tải projection, không ghi analytics lượt xem. Controller xử lý analytics cho từng request thành công, nên background refresh không tạo lượt xem giả. Việc ghi analytics vẫn tốn MongoDB I/O.

## Request cache trống

Mỗi request tự gọi Redisson `tryLock(waitTime, leaseTime)`; Redisson RLock chờ bằng Pub/Sub và retry, adapter không polling cache. Lấy được khóa phải kiểm tra lại cache/generation. Có payload thì dùng lại; chưa có mới gọi loader. Request timeout kiểm tra cache lần cuối, có bản cũ hợp lệ thì trả bản cũ và lên lịch refresh, còn không có thì ném `CatalogCacheUnavailable`.

`GlobalExceptionHandler` chuyển exception thành HTTP 503, `Retry-After: 1`, envelope `success/message/code/result`. Request lỗi không chạy `RecordProductViewUseCase`. Frontend dùng luồng hiển thị lỗi API hiện có; server không tự retry/fallback DB.

## Bảo vệ publish và unlock

Publish kiểm tra owner hash field của Redisson và generation trong cùng script với SET payload/TTL. Owner có dạng `<client-id>:<thread-id>` của Redisson 4.8.0. Phụ thuộc định dạng này được pin bằng version và test Redis thật; phải chạy test khi nâng thư viện.

Lease cố định mặc định 10 giây; chưa bật watchdog. Owner hết lease hoặc generation đổi không được publish. `unlock()` của Redisson kiểm tra owner; lỗi unlock/lease hết không che lỗi loader. Redis đang một instance, allkeys-lru có thể evict khóa. Vì vậy mục tiêu là chỉ một owner hợp lệ thực hiện refresh trong điều kiện bình thường, không cam kết đúng một truy vấn DB tuyệt đối nếu lease hết/Redis failover/eviction khi tác vụ cũ vẫn chạy.

Refresh lỗi giữ payload cuối cùng đến hard TTL, không publish lỗi hoặc kéo dài stale vô hạn. Một request sau có thể kích hoạt thử refresh lại; hiện chưa có backoff riêng cho lỗi loader. Payload chưa đủ hot hoặc vượt giới hạn không được lưu, nên có thể có nhiều lượt tải nối tiếp.

## Generation và nghiệp vụ

Mongo listener của API/worker vẫn xoay generation UUID khi ghi liên quan hoặc commit. READ/PUBLISH đều kiểm tra token. Không trả cache generation cũ sau invalidation đã được quan sát; request đang chạy vẫn có thể trả snapshot đã đọc trước invalidation. Mongo commit và Redis invalidation không phải một distributed transaction; writer bên ngoài cụm hoặc process chết giữa commit/invalidation vẫn có cửa sổ dữ liệu cũ tối đa hard TTL nếu không có invalidation được ghi nhận.

Counter hot: 3 lượt/60 giây, tối đa 10.000 ID/JVM; payload tối đa 64 KB/detail, 1 MB/catalog. Giữ admission như trước. Checkout không gọi cache này: giá từ DB, tồn kho cập nhật có điều kiện, transaction và idempotency MongoDB giữ nguyên.

## Cấu hình

| Biến | Mặc định |
| --- | ---: |
| `CATALOG_CACHE_TTL_SECONDS` | 30 |
| `CATALOG_CACHE_STALE_SECONDS` | 60 |
| `CATALOG_CACHE_LOCK_WAIT_MS` | 2000 |
| `CATALOG_CACHE_LOCK_LEASE_MS` | 10000 |
| `CATALOG_CACHE_REFRESH_THREADS` | 2 |
| `CATALOG_CACHE_REFRESH_QUEUE_CAPACITY` | 32 |

Redis connect/command timeout 250 ms, retry suppression 1 giây như trước. Lazy Redisson initialization cho phép app khởi động khi Redis chưa sẵn sàng nhưng catalog cache-enabled sẽ 503. Khi shutdown, refresh executor được dừng trước Redis clients nhờ dependency lifecycle Spring.

## Metrics và kiểm thử

- `miroir_catalog_cache_requests_total`: `hit`, `stale`, `miss`, `unavailable`, `decode_error`, `redis_error`, `not_admitted`, `oversized`, `bypass`.
- `miroir_catalog_product_cache_requests_total`: các sự kiện gắn với detail; không nhãn product ID.
- `miroir_catalog_cache_refresh_total`: `scheduled`, `rejected`, `busy`, `already_fresh`, `generation_changed`, `completed`, `failed`, `interrupted`, `redis_error`. `completed` nghĩa loader kết thúc; kiểm tra thêm `lost` nếu publish bị từ chối.
- `miroir_catalog_cache_loads_total{reason="locked|refresh"}`: loader được gọi khi có lease; không còn nhánh `wait_timeout`/`redis_unavailable` fallback.
- `miroir_catalog_cache_lock_requests_total`: cold lock attempts/acquired/reused/timeout, lost publish và release errors.

Test Redis dùng namespace UUID riêng, không xóa key của runtime. Test có ghi dữ liệu/ngắt Redis chỉ chạy Mongo fixture localhost. Kết quả sau triển khai được tổng hợp ở `work/swr-validation.json`, log `work/swr-*`. Không dùng bài này để suy ra RPS/công suất mới.


## Kết quả xác nhận

| Phạm vi | Kết quả |
| --- | --- |
| Maven verify | 2.170 test, 0 failure/error/skipped |
| Architecture | 742 file Java đạt |
| HTTP đa instance | 16 tình huống đạt |
| Stale trong lúc giữ khóa refresh | 40 request trả bản cũ, đủ 40 view, không gọi loader trong lúc khóa bị giữ |
| Background refresh sau nhả khóa | 1 loader thay payload bằng dữ liệu DB mới |
| Cold cache bị giữ khóa | 40 request nhận 503 + Retry-After, 0 fallback loader, 0 view |
| Analytics toàn bài HTTP | 124 request thành công = 124 events |
| Generation | Archived product trả 404 ở cả hai API, không trả stale generation cũ |
| Queue refresh đầy/invalidation khi queued | Request vẫn nhận stale hợp lệ; task queued cũ không đọc DB |
| Checkout | Conditional stock/idempotency và kiểm tra giá/tồn kho DB đạt |
| Browser E2E | 34 bước + 4 đối chiếu dữ liệu đạt |
| Frontend live | 9 kiểm tra qua 5175 → 5003/Atlas đạt |
| Monitoring/security | 10 kiểm tra đạt; cả 2 API và worker UP |

Artifact đã đưa lên cụm: `6A259457A93ED74BB1B186F548F105DBA67D8616DE0339E1C7CFF347E498BDB7`. Đã dừng Vite test 5174, provider fixture 5020 và Mongo test container; giữ frontend 5175, Nginx 5003, API 5101/5102 và worker 5103 dùng Atlas/Redis thật. Bản rollback trước SWR: `work/swr-rollback/miroir.jar`.
