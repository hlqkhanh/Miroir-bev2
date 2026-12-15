# Redis catalog cache — 06/12/2026

Đây là báo cáo lần triển khai ban đầu. Ngày 07/12 đã bổ sung cache chi tiết sản phẩm hot, tách analytics khỏi loader và triển khai artifact mới; xem [HOT_PRODUCT_CACHE.md](HOT_PRODUCT_CACHE.md) để biết trạng thái hiện tại. PID, hash và kết quả bên dưới là lịch sử ngày 06/12.

Đã bật trên một backend Java cổng 5003, PID 11096; Socket.IO 5004 và frontend-java 5175 được giữ nguyên. Không triển khai Nginx, thêm worker/API instance hoặc thay frontend trong thay đổi này.

Artifact SHA-256: `2FF478C321E1DD0DEDE3B316FE3C8E792316855EBDD63149B5E51ECBE961AD42`. Atlas thật, worker/index initialization vẫn tắt như trước.

Redis 7.4.12 tại 127.0.0.1:6380, maxmemory 64 MB/allkeys-lru. Image digest: `redis@sha256:7f7d30b7fdd09467bac58198a1f166dd69789d348d4fe859cccb20e0cf287fbe`.

Cache GET list/search/filter/pagination sản phẩm, outfits và shop công khai. TTL 30 giây + jitter tối đa 10%. Không cache product detail có analytics, cart, checkout, token hoặc admin data. DTO và envelope, trường thiếu/null giữ nguyên.

Cache miss cùng key được phối hợp bằng future trong JVM; key khác không dùng chung khóa. Không có distributed lock. Ghi MongoDB liên quan và commit thành công tăng generation; lượt tải cũ không thể điền cache cho generation mới. Namespace mới sau restart, entry cũ tự hết hạn. Không dùng KEYS/FLUSHDB trong runtime.

| Kiểm tra | Kết quả |
|---|---|
| Java verify | 2140 test; 0 failure, 0 error, 0 skipped |
| Browser E2E với Redis cache bật | 34 bước trên 5 suite đạt |
| Đối chiếu dữ liệu sau E2E | 4 kiểm tra đạt: order, tồn kho, try-on settlement, không tính usage hai lần |
| HTTP cache fixture | 7 kiểm tra đạt |
| Frontend thật 5175 → Java/Atlas 5003 | 9 kiểm tra đạt |
| Monitoring/security | 10 kiểm tra đạt |

Các kiểm tra cache gồm hit không đọc MongoDB; cập nhật sản phẩm được thấy ngay; 30 request cùng miss chỉ có 1 loader; query/page tách biệt; TTL hết hạn; product detail vẫn ghi analytics; dừng Redis vẫn có API/health UP và dữ liệu đúng sau phục hồi. Unit/integration test bổ sung race khi write diễn ra trong lúc loader chạy, transaction commit/rollback, malformed entry và restart namespace.

Bộ E2E dùng provider giả lập và database local riêng. Assertion cuối trong verify-data trước đây đọc `body.status` theo envelope cũ; đã sửa thành kiểm tra `success/code/result.status`, chạy lại đối chiếu dữ liệu và đạt. Các luồng UI không thay đổi để làm test đạt.

| API | Median trước | Median sau | p95 trước | p95 sau |
|---|---:|---:|---:|---:|
| /api/catalog/products?page=1&limit=12 | 365.9 ms | 16.2 ms | 380.7 ms | 24.6 ms |
| /api/catalog/products?page=2&limit=12 | 358.7 ms | 9.1 ms | 368.5 ms | 198.2 ms |
| /api/catalog/outfits?page=1&limit=12 | 289.9 ms | 5.6 ms | 322.5 ms | 184.8 ms |
| /api/catalog/shops/18eb1bc9-e5e2-47a7-8840-c87ce3a21c40 | 173.0 ms | 5.0 ms | 174.9 ms | 95.0 ms |

Mỗi lượt có 10 mẫu tuần tự/API, một số route trong lượt sau có cold miss đầu tiên. Bốn payload có cùng hash trước/sau. Không suy ra giới hạn RPS từ bảng này; điều kiện mạng/JIT và cache warm ảnh hưởng số đo. Không thay DB/index/heap giữa hai lượt.

**Giới hạn:** chỉ phối hợp một JVM. Ghi bằng công cụ/script/Node ngoài backend, hoặc điều kiện hết hạn gói theo thời gian, có thể chưa phản ánh trong tối đa 33 giây với TTL mặc định. Checkout vẫn kiểm tra từ MongoDB và không dựa vào catalog cache. Redis hỏng sẽ quay về tải MongoDB nên không bảo đảm chống quá tải trong tình huống đó.

Khởi động Redis: `docker compose -f cache/compose.yml up -d --wait`. Khởi động backend bằng launcher hiện có: `./tools/start-live-check.ps1 -EnableCatalogCache` khi 5003/5004 đã trống. Các cấu hình khác xem [cache/README.md](../cache/README.md).

Log và dữ liệu chi tiết: `work/redis-cache-java-verify.log`, `work/redis-cache-browser-e2e.log`, `work/redis-cache-browser-data-verification.log`, `work/redis-cache-http-validation.json`, `work/redis-cache-live-before.json`, `work/redis-cache-live-after.json`, `work/redis-cache-live-frontend.log`, `work/redis-cache-monitoring.log`. Bản JAR trước triển khai được giữ tại đường dẫn trong `work/redis-cache-rollback-path.txt`.
