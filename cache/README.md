**Cập nhật 08/12:** hiện dùng stale-while-revalidate: soft TTL khoảng 30–33 giây, thêm stale window 60 giây. Cache trống hết chờ hoặc Redis không xác minh được generation trả 503, không fallback DB. Xem [cơ chế hiện tại](../docs/REDIS_CACHE_LOCK.md). Các kết quả tải bên dưới thuộc phiên bản trước.

# Redis cache catalog dùng chung

Triển khai hiện tại là hai API và một worker qua Nginx: xem [hướng dẫn chạy và kiến trúc](../docs/DISTRIBUTED_DEPLOYMENT.md). Counter hot vẫn riêng từng JVM; đã bỏ single-flight, dùng Redisson RLock khi miss; payload và generation chung trong Redis. Cache miss dùng [distributed lock có lease và kiểm tra sở hữu](../docs/REDIS_CACHE_LOCK.md). Các báo cáo ngày 06–07/12 mô tả trạng thái một instance trước khi thay đổi này.

## Chạy

```powershell
docker compose -f cache/compose.yml up -d --wait
```

Redis chỉ publish trên `127.0.0.1:6380`, giới hạn dữ liệu 64 MB, eviction `allkeys-lru`, không lưu bền cache xuống disk. Không dùng database Redis này cho session, queue hoặc tồn kho. Docker image là `redis:7.4-alpine`; phiên bản/digest thực tế được ghi trong báo cáo triển khai.

Trong môi trường khởi động Java:

```dotenv
CATALOG_CACHE_ENABLED=true
CATALOG_CACHE_TTL_SECONDS=30
CATALOG_REDIS_HOST=127.0.0.1
CATALOG_REDIS_PORT=6380
CATALOG_REDIS_DATABASE=0
CATALOG_REDIS_PASSWORD=
```

Mặc định code để cache tắt để các môi trường hiện có không bắt buộc có Redis. Cụm hiện tại khởi động bằng `tools/start-distributed.ps1`; gateway 5003, API 5101/5102 và worker 5103. Không chạy launcher một instance trên cổng gateway đang dùng.

## Phạm vi

- GET `/api/catalog/products`: danh sách, search, filter, phân trang.
- GET `/api/catalog/outfits`.
- GET `/api/catalog/shops/{shopId}`.
- GET `/api/catalog/products/{productId}`: chỉ lưu payload của sản phẩm hot; từng request vẫn ghi lượt xem riêng.

Cache payload DTO công khai, giữ envelope `success/message/code/result` và giữ phân biệt trường thiếu với null. Không cache token, cart, checkout hoặc dữ liệu quản trị. Không sử dụng cache catalog để kiểm tra giá/tồn kho lúc checkout.

Chi tiết sản phẩm được lưu từ lượt đọc thứ 3 trong cửa sổ cố định 60 giây. Bộ đếm Caffeine trong RAM chỉ giữ metadata của tối đa 10.000 ID, không giữ payload sản phẩm. Payload chi tiết tối đa 64 KB, dùng chung Redis 64 MB và TTL/jitter của catalog. Counter hết hạn không xóa ngay payload Redis còn TTL. Cache hit và request dùng chung loader vẫn ghi sự kiện `product_view` riêng bên ngoài loader. Xem cấu hình, luồng và kết quả kiểm thử tại [HOT_PRODUCT_CACHE.md](../docs/HOT_PRODUCT_CACHE.md).

Key tách theo resource, tham số query có kiểu và phân trang đã chuẩn hóa; không phụ thuộc thứ tự tham số HTTP. Key được SHA-256 trước khi ghi Redis. Entry có TTL 30 giây cộng jitter tối đa 10%; payload trên 1 MB và key đầu vào quá dài không được lưu.

## Cache miss và đồng thời

```text
Request → Redis hit → DTO → JSON
        → Redis miss → một loader/key trong JVM → MongoDB → Redis → DTO
```

Các request cùng key đang tải dùng chung future trong từng JVM; không giữ bản sao catalog dài hạn trong RAM. Coordinator mỗi JVM dùng lease Redis theo key/generation để phối hợp miss liên instance. Lấy khóa phải đọc lại cache; Lua kiểm tra owner token và generation trước khi ghi payload, kiểm tra token trước khi nhả khóa. Key khác không bị chặn. Payload của API 1 được API 2 dùng ngay dù counter RAM API 2 chưa đủ hot.

Lease mặc định 10 giây, chờ khoảng 2 giây, poll 35–44 ms. Hết chờ/Redis lỗi thì fallback DB không ghi cache khi không có khóa. Sản phẩm lạnh hoặc payload quá lớn vẫn không được lưu, nên có thể tải DB nhiều lần. Không cam kết một loader tuyệt đối khi lease hết hạn/khóa bị eviction; khóa này không bảo vệ tồn kho.

## Vô hiệu hóa

Mongo command listener theo dõi ghi thành công vào products, shops, shop_owners, outfits, orders, catalog_sales và product_reviews. Áp dụng được cả repository MongoTemplate và generic Store hiện có. Ghi liên quan tăng generation trong RAM; commit transaction thành công tăng lại generation để loại bản cache có thể được nạp trước commit. Có thể vô hiệu hóa dư khi transaction rollback/không liên quan; không làm cache sai.

Key có namespace ổn định theo database/schema v4 và generation token dùng chung. Invalidation đặt token UUID mới trong Redis; token ngẫu nhiên cũng được khởi tạo khi generation key bị eviction hoặc Redis restart, nên không tái sử dụng thế hệ cũ. Lượt tải cũ không điền vào namespace mới. Không chạy `KEYS`, `FLUSHDB` hoặc xóa toàn bộ Redis khi cập nhật sản phẩm.

Listener của cả hai API và worker đều xoay generation chung. Ghi từ Node/script/Atlas ngoài cụm, thay đổi theo thời gian, hoặc process chết giữa Mongo commit và Redis invalidation có thể để cache cũ đến TTL + jitter. Đây là giới hạn nhất quán của catalog cache, không áp dụng cho checkout. Chưa có change stream/outbox invalidation bền vững; không cam kết cache nhất quán mạnh.

## Khi Redis lỗi

Connect/command timeout 250 ms, tạm bỏ qua Redis trong 1 giây sau lỗi. API vẫn dùng MongoDB, giữ nguyên lỗi nghiệp vụ gốc; cache không khiến health MongoDB thành DOWN. Không thêm Redis vào health bắt buộc. Khi Redis phục hồi, cache được điền lại; generation vẫn tăng khi dữ liệu thay đổi trong thời gian Redis lỗi.

Cache không bảo đảm chống quá tải lúc Redis hỏng hoặc khi nhiều key cùng miss. Không đổi cơ chế RateLimiter/Bulkhead/Circuit Breaker, worker, chat hoặc frontend trong thay đổi này.

## Quan sát và kiểm thử

Metrics ở endpoint Prometheus có token hiện tại:

- `miroir_catalog_cache_requests_total{result="hit"}`
- Các result khác: `miss`, `redis_error`, `decode_error`, `bypass`.
- `miroir_catalog_cache_invalidations_total`.
- `miroir_catalog_product_cache_requests_total`: riêng chi tiết sản phẩm, thêm `not_admitted` và `oversized`.
- `miroir_catalog_product_cache_tracked`: số ID đang được theo dõi trong RAM; không gắn nhãn ID sản phẩm.

Bản hiện tại không phát sinh `coalesced`; mỗi request miss tham gia Redisson riêng. Dữ liệu lịch sử trước khi chuyển vẫn có thể chứa nhãn này. Đối chiếu tốc độ Mongo command và latency API trước/sau trên cùng workload.

```powershell
$env:MIROIR_TEST_MONGO_URI='mongodb://127.0.0.1:27029/?directConnection=true'
$env:MIROIR_TEST_REDIS_PORT='6380'
./run.ps1 Verify
```

Integration test tạo database/prefix UUID riêng, không sửa Atlas hoặc dùng FLUSHDB. Báo cáo HTTP kiểm chứng cache và Redis outage nằm trong `work/redis-cache-*`.
