# Cache chi tiết sản phẩm hot — 2026-12-07

**Cập nhật 08/12:** tài liệu này giữ quyết định và kết quả của lần triển khai ban đầu. Đã thêm stale-while-revalidate và cold-timeout 503; xem [cơ chế hiện tại](REDIS_CACHE_LOCK.md). Generation đã chuyển từ RAM sang Redis chung cho hai API/một worker; counter hot vẫn riêng từng JVM. Hành vi hiện tại và cách chạy nằm ở [DISTRIBUTED_DEPLOYMENT.md](DISTRIBUTED_DEPLOYMENT.md).

## Luồng và cấu hình

`CatalogController.product` nhận GET `/api/catalog/products/{productId}` rồi gọi port `CatalogReadCache.getHotProduct`. Adapter Redis tăng bộ đếm RAM theo ID, đọc Redis và dùng Redisson RLock khi miss, không gom Future trong JVM. `GetCatalogProductUseCase` chỉ tải projection từ MongoDB; controller luôn gọi `RecordProductViewUseCase` sau khi lấy được sản phẩm, trước khi trả JSON.

Vì analytics nằm ngoài loader, cache hit và các request chờ khóa Redisson vẫn ghi từng sự kiện độc lập. Đây là lượt gọi API thành công, không phải số người xem duy nhất. Lỗi đọc sản phẩm/404 không tạo lượt xem; lỗi ghi analytics vẫn được trả ra như trước.

| Biến môi trường | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `CATALOG_CACHE_ENABLED` | `false` | Bật rõ ràng bằng launcher `-EnableCatalogCache` |
| `CATALOG_PRODUCT_HOT_THRESHOLD` | `3` | Ngưỡng request để cho phép lưu payload |
| `CATALOG_PRODUCT_HOT_WINDOW_SECONDS` | `60` | Cửa sổ cố định từ lần tạo counter; đọc không kéo dài cửa sổ |
| `CATALOG_PRODUCT_HOT_MAX_TRACKED` | `10000` | Giới hạn số counter Caffeine; có eviction và expiry |
| `CATALOG_PRODUCT_CACHE_MAX_BYTES` | `65536` | Payload chi tiết lớn hơn vẫn trả đầy đủ nhưng không lưu Redis |
| `CATALOG_CACHE_TTL_SECONDS` | `30` | TTL cộng jitter ngẫu nhiên tối đa 10%, khoảng 30–33 giây |

Hai lượt đọc tuần tự đầu tải DB, lượt thứ ba lưu Redis, các lượt sau dùng cache. Với request đồng thời, counter tăng trước khi lấy khóa Redisson; loader có thể được phép lưu ngay khi đủ ngưỡng. Counter cũng ghi nhận lần thử đọc ID không tồn tại nhưng lỗi/404 không lưu payload. Counter bão hòa ở ngưỡng để tránh tràn số.

RAM chỉ giữ ID/counter; JSON chi tiết nằm trong Redis, chung ngân sách 64 MB `allkeys-lru` với cache danh sách. Khởi động lại mất counter và dùng namespace mới. Không có local payload cache hay distributed lock. Single-flight chỉ phối hợp trong một JVM.

## Giữ dữ liệu và API

Giữ nguyên route, status, envelope `success/message/code/result`, và phân biệt trường thiếu/null. Dữ liệu cache dùng codec của `ResponseMapper` như các endpoint catalog khác. Sản phẩm không đủ điều kiện bán vẫn trả 404 khi loader đọc DB.

Listener Mongo hiện có vô hiệu hóa generation khi backend ghi thành công vào các collection liên quan và khi commit transaction. Counter hot được giữ qua invalidation, nhưng loader của generation cũ không thể ghi vào generation mới. Cập nhật sản phẩm, tồn kho và đơn hàng qua backend đều áp dụng cơ chế này.

Checkout không đọc catalog cache: giá được lấy từ DB và tồn kho được cập nhật có điều kiện trong transaction hiện có. Kiểm thử cố tình sửa trực tiếp DB để tạo cache giá/tồn kho cũ, rồi xác nhận checkout dùng giá mới và từ chối khi DB hết hàng.

Redis lỗi: fallback MongoDB, vẫn ghi lượt xem và không làm Redis thành điều kiện health bắt buộc. Timeout/retry suppression giữ cơ chế catalog sẵn có. Nhiều ID lạnh hoặc Redis hỏng vẫn có thể tạo tải DB lớn; cache này không thay thế giới hạn tải.

Writer bên ngoài MongoClient của backend (script, Node hoặc Atlas UI) không kích hoạt listener; catalog có thể cũ đến TTL+jitter. Đây vẫn là thiết kế một instance. Chưa hỗ trợ invalidation liên instance hoặc writer bên ngoài bằng change stream.

## Cơ chế generation và quyết định giữ thiết kế hiện tại

Đã thống nhất ngày 07/12/2026: giữ generation chung cho catalog như đang triển khai; chưa chuyển sang vô hiệu hóa riêng từng sản phẩm.

Generation là số phiên bản cache trong RAM, được quản lý bằng `AtomicLong` tại `RedisCatalogReadCache`. Key Redis chứa namespace của tiến trình, generation và hash của resource/query. Ví dụ rút gọn:

```text
Generation 10:
  catalog:10:product-A
  catalog:10:product-B
  catalog:10:products-query-X

Cập nhật sản phẩm A thành công → generation tăng thành 11.

Request mới tìm key thuộc generation 11.
Key generation 10 không còn được request mới sử dụng và tự hết TTL.
```

Đây là vô hiệu hóa logic, không phải xóa ngay toàn bộ key Redis. Vì dùng chung generation, sửa một sản phẩm hiện cũng làm chi tiết sản phẩm khác và các danh sách catalog phải tải lại khi được truy cập. Phạm vi rộng giúp tránh bỏ sót những danh sách search/filter/sort/shop bị ảnh hưởng bởi thay đổi giá, trạng thái hoặc tồn kho. Counter hot trong RAM không bị reset bởi thao tác này.

Generation còn bảo vệ lúc loader cũ đang chạy:

```text
1. Request A bắt đầu tải DB, giữ revision = 10.
2. Backend cập nhật sản phẩm → generation = 11.
3. A tải xong, so sánh revision với generation hiện tại.
4. Nếu khác nhau, A không ghi kết quả vào Redis.
```

Điều kiện trong adapter:

```java
if (revision == generation.get()) {
    write(redisKey, encoded, productId);
}
```

Key ghi sử dụng revision đã lấy từ đầu. Nếu invalidation xảy ra sau phép so sánh nhưng trước khi ghi Redis, kết quả chỉ đi vào namespace generation cũ, không điền vào generation mới. Request đang chạy hoặc đang chờ chung loader vẫn có thể nhận kết quả vừa đọc; cơ chế này không bảo đảm mọi request đang chạy lập tức nhìn thấy dữ liệu mới và không hủy các request đó.

Generation có ý tưởng kiểm tra version tương tự optimistic locking, nhưng không phải khóa cập nhật DB:

| Cơ chế | Mục đích | Khi version đã đổi |
| --- | --- | --- |
| Cache generation | Ngăn kết quả loader cũ được dùng làm cache mới | Bỏ qua ghi hoặc ghi vào generation cũ không còn được dùng |
| Optimistic locking của entity | Phát hiện cập nhật DB dựa trên phiên bản cũ | Cập nhật có điều kiện thất bại; xử lý conflict/retry |

Generation không ngăn hai request sửa cùng sản phẩm, không thay thế transaction hoặc điều kiện cập nhật tồn kho, và không phải distributed lock. Nó chỉ được quản lý trong một JVM hiện tại.

Hướng cải tiến có thể xem xét sau: version riêng cho chi tiết từng sản phẩm và generation riêng cho nhóm danh sách; vẫn phải bảo vệ loader đang chạy, thay vì chỉ `DEL` key chi tiết. Đây là đề xuất, chưa phải hành vi đang triển khai.

## Quan sát và kiểm thử

Prometheus: `miroir_catalog_product_cache_requests_total{result="hit|miss|not_admitted|oversized|redis_error|decode_error|bypass"}` và gauge `miroir_catalog_product_cache_tracked`. Không có nhãn product ID. Cache hit vẫn có Mongo insert analytics; so sánh số `find` trên products để đánh giá giảm truy vấn đọc, không kỳ vọng tổng Mongo command bằng 0.

- `work/hot-product-cache-java-verify.log`: toàn bộ Maven verify, 2.149 test, 0 lỗi/failure/skipped; architecture check 738 file Java.
- `work/hot-product-cache-http.json`: 7 kiểm tra HTTP, 49 request chi tiết thành công và đúng 49 sự kiện. Bao gồm admission, 30 request đồng thời, TTL, invalidation, 404, giá/tồn kho DB tại checkout và Redis outage.
- `tools/verify-hot-product-cache.cjs` chỉ chạy với fixture MongoDB local, không sửa giá/tồn kho Atlas và từ chối dừng Redis khi backend thật 5003 đang chạy.

| Kiểm tra đã hoàn tất | Kết quả |
| --- | --- |
| Java Maven verify | 2.149 test, 0 failure/error/skipped |
| Architecture | 738 file Java đạt |
| HTTP hot product | 7 đạt; 49 request thành công = 49 sự kiện |
| HTTP hồi quy cache catalog | 7 đạt |
| Browser E2E với cache bật | 34 bước đạt trên 5 suite |
| Đối chiếu dữ liệu E2E | 4 đạt: trạng thái đơn/hoàn hàng, tồn kho, settlement và chống tính usage hai lần |
| Frontend 5175 → backend 5003/Atlas thật | 9 đạt, không có JavaScript runtime error hoặc HTTP 5xx |
| Monitoring/security | 10 đạt; Prometheus scrape và Grafana datasource/dashboard hoạt động |
| Cache trên runtime thật | 4 lần đọc liên tiếp xác nhận 4 cache hit bằng metrics |

Browser workflow E2E sử dụng Mongo replica set local và provider HTTP giả lập; không gọi thanh toán hoặc AI tính phí. Kiểm tra frontend thật chỉ đọc catalog và ghi lượt xem thông thường. Không thay đổi giá/tồn kho sản phẩm trên Atlas.

Đã chạy artifact mới SHA-256 `EC971D49E1AC886927374479D89B3796B4428A75714A8ADA81D77AF6DDF14533` trên API 5003, Socket.IO 5004; frontend-java tại `http://127.0.0.1:5175`. Cache bật, workers/index initialization giữ tắt như runtime trước. Giữ JAR trước triển khai trong `work/hot-product-cache-rollback/miroir.jar`. Đã dừng API/frontend/provider fixture và Mongo test container sau kiểm thử; Redis cùng monitoring vẫn chạy.

Báo cáo tổng hợp: `work/hot-product-cache-validation.json`. Log và bản sao kết quả dùng prefix `work/hot-product-cache-*`, gồm `browser-summary.json`, `data-checks.json`, `list-regression.json`, `live-frontend.json`, `monitoring.json` và `live-smoke.json`. Đây là báo cáo kiểm thử chức năng, không khẳng định thông lượng tối đa mới.

Sau đó đã đo tải lại ngày 07/12 bằng k6, A/B cùng artifact với cache tắt/bật: [báo cáo hiệu năng catalog](../load-tests/catalog/reports/catalog-redis-2026-12-07.md). 200 VUs trong 120 giây đạt 25,08 RPS / p95 10.021,80 ms khi tắt và 2.840,87 RPS / p95 127,93 ms khi bật, không lỗi; đây là các key cố định được đọc lặp lại, chưa phải trần tải toàn hệ thống. Chi tiết sản phẩm đo riêng ở 5 RPS giảm p95 từ 350,19 xuống 65,28 ms; mỗi biến thể 301 request thành công và 301 insert analytics. Backend cuối bài giữ cache bật, frontend/monitoring đã kiểm tra lại.
