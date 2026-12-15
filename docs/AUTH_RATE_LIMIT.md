# Miroir — giới hạn login và OTP/quên mật khẩu

Triển khai 09/12/2026. Giữ URI, command, JSON thành công và nghiệp vụ xác thực/reset hiện tại. Request vượt hạn mức nhận HTTP 429 với envelope `success/message/code/result` và `Retry-After`. Không áp dụng hạn mức này lên đăng ký, catalog, checkout, AI hay webhook.

## Hai lớp phối hợp

```text
Frontend → Nginx 5003
             │ Giới hạn theo IP kết nối thật tới gateway
             ↓
         API 5101 hoặc 5102
             │ Jackson đọc command → AuthRateLimitAdvice
             │ Redis: login theo email; OTP theo subject + tổng luồng nguyên tử
             ↓
         Tìm tài khoản / BCrypt / OTP / gửi email / đổi mật khẩu
```

- Nginx dùng `$binary_remote_addr`, không tin IP do client tự đưa vào `X-Forwarded-For`. Chỉ POST tiêu quota; OPTIONS/CORS được chuyển tiếp bình thường. Nếu sau này thêm load balancer/CDN phía trước, cần cấu hình real-IP với danh sách proxy tin cậy; không tin tùy ý header client.
- Login không còn hạn mức tổng 20 request/s. Redis chỉ kiểm tra email, dùng chung giữa hai API và mọi loại tài khoản. OTP vẫn có cả subject và tổng luồng. Gọi trực tiếp API bỏ qua lớp IP của Nginx; cổng API chỉ publish localhost trong Compose.
- `AuthRateLimitAdvice` áp dụng cho `PublicLoginCommand`/`LoginCommand`/`PasswordResetCommand` của đúng hai controller. Chạy sau JSON binding và trước controller/use case; không cần thêm quota check thủ công vào từng API.
- API login chung và ba endpoint user/shop/admin cũ chia sẻ cùng quota email. Form mới không dò vai trò. Email được trim/lowercase như nghiệp vụ hiện tại. OTP theo email + accountType chuẩn hóa; verify và confirm dùng chung budget.

## Ngưỡng ban đầu

| Luồng | Nginx mỗi IP | Redis tổng cả hai API | Redis mỗi subject |
| --- | --- | --- | --- |
| Login, API chung và các API cũ | 5 request/s, burst=20 | Không áp dụng | Capacity 15, refill 15/phút, chung email giữa các vai trò |
| Gửi OTP/reset request | 6 request/phút, burst=3 | Capacity 5, refill 5/s | Capacity 3, refill 3/15 phút, theo email/accountType |
| Verify + confirm OTP | 2 request/s, burst=8 | Capacity 10, refill 10/s | Capacity 10, refill 10/15 phút, dùng chung cho verify/confirm |

Đây là cấu hình khởi đầu có thể điều chỉnh, không phải công suất production đã được xác định. Redis dùng token bucket với refill liên tục, không phải cứ đầu phút reset cả bộ đếm. Nginx dùng leaky bucket, `nodelay`: vượt burst bị từ chối ngay, không giữ hàng nghìn request chờ. Burst của Nginx là số request vượt tốc độ trung bình được nhận thêm.

Quota tính số lần gọi, gồm đăng nhập thành công/thất bại và reset request được nghiệp vụ trả cooldown mà không gửi lại mail. Không khóa hay sửa trạng thái tài khoản trong MongoDB. Cooldown OTP 60s, hạn mã, số lần thử trên challenge và mã dùng một lần hiện có vẫn giữ nguyên.

## Redis chung và xử lý lỗi

- `cache/compose.yml` thêm `auth-redis` port 6381; hai API cùng kết nối tới nó. Redis catalog 6380 và generation/cache hiện tại không đổi.
- Redis auth có 64 MB `maxmemory`, `noeviction`. Tách khỏi Redis catalog `allkeys-lru` để payload cache không đẩy mất counter bảo vệ xác thực. Đây là một Redis dùng chung cho cả hai API, không phải bộ đếm riêng từng JVM.
- `RedisAuthRateLimiter` dùng một Lua script với số bucket theo policy: login chỉ có email; OTP có global và subject, kiểm tra cả hai trước khi cùng tiêu quota. Redis TIME quyết định refill; request bị từ chối không tiêu token, không kéo dài TTL. OTP hết global không tạo subject key mới.
- Key subject được HMAC-SHA256, không lưu email/password/OTP/token trong key hoặc metric label. Prefix tách theo DB và version. Các bucket tự hết hạn khi đã đủ thời gian hồi đầy; đồng hồ JVM không quyết định refill.
- Redis lỗi, timeout hoặc hết bộ nhớ: auth trả 503 + `Retry-After: 1`, không bỏ qua limiter rồi gọi MongoDB/BCrypt/mail. Catalog và request dùng JWT sẵn có không phụ thuộc Redis auth này.
- Redis auth hiện chưa có HA/persistence; restart làm reset quota, không cam kết giữ hạn mức qua restart. Nginx vẫn có lớp IP riêng. Việc cấp phép của limiter không thay transaction hoặc idempotency nghiệp vụ.

## HTTP và frontend

- Backend dùng `GlobalExceptionHandler`: 429 cho quota, 503 cho Redis unavailable, cùng envelope có kiểu. `Retry-After` được expose qua CORS.
- Nginx trả JSON 429 cùng envelope, `Retry-After`, `Cache-Control: no-store`, `X-Instance-Id: gateway`. Backend trả instance ID API. Error CORS ở gateway chỉ phản chiếu Origin cho thông báo 429 công khai, không cho phép đọc response xác thực thành công từ origin không hợp lệ.
- Chỉ sửa bản sao `frontend-java`. Form chung chọn khách hàng/chủ shop và gọi một lần `/api/auth/login`; admin có trang riêng. Không còn dò vai trò. UI giữ nguyên message backend và hiển thị Retry-After riêng; modal reset không chuyển bước khi bị 429. Xem [luồng đăng nhập chung](COMMON_LOGIN.md).
- Sửa encoding Windows-1252 của `PasswordResetModal.jsx` sang UTF-8; giữ nội dung và khôi phục đúng dấu đóng ×.

## Cấu hình và chạy

`tools/start-distributed.ps1 -DockerApi` khởi động cả hai Redis, bật `AUTH_RATE_LIMIT_ENABLED=true` cho API, tắt cho worker; truyền cùng cấu hình và key secret cho hai API. `AUTH_REDIS_HOST/PORT/PASSWORD` độc lập với catalog. Ngưỡng backend được cấu hình bằng các biến `AUTH_RATE_LOGIN_*`, `AUTH_RATE_RESET_REQUEST_*`, `AUTH_RATE_RESET_CODE_*` trong `.env.example`. Login chỉ có `SUBJECT_CAPACITY/SUBJECT_SECONDS`; OTP giữ `GLOBAL_CAPACITY/GLOBAL_SECONDS/SUBJECT_CAPACITY/SUBJECT_SECONDS`. Các biến `AUTH_RATE_LOGIN_GLOBAL_*` cũ không còn được đọc.

HMAC mặc định dùng JWT_SECRET chung, có thể đặt AUTH_RATE_LIMIT_KEY_SECRET riêng và phải giống nhau giữa các API. Cấu hình standalone không bật biến AUTH_RATE_LIMIT_ENABLED thì không kích hoạt advice admission; launcher hai API chủ động bật nó. Không đặt secret trong source hoặc báo cáo.

Ngưỡng gateway ở `deploy/distributed/nginx.conf` và `nginx.docker-api.conf`; chạy `nginx -t` và reload sau khi chỉnh. Thay ngưỡng backend cần triển khai cấu hình cho cả hai API. Không bật `proxy_intercept_errors` cho 429 backend; giữ chính sách không replay POST đã gửi.

## Kiểm chứng phiên bản ban đầu (trước khi bỏ hạn mức tổng login)

- Maven verify: **2.178 test, 0 failure/error/skipped**; gồm 8 test mới về Redis thật và advice/error contract. Bằng chứng `work/auth-rate-validation/full-verify.log`, `test-counts.json`.
- Architecture: **746 file Java đạt**, `architecture.log`.
- **12 HTTP checks** trên hai container API fixture + Nginx + auth Redis fixture riêng. Bao gồm login/JWT liên instance, quota chung/case normalization/role rotation/global, OTP đầy đủ và cooldown/one-use, Redis outage/restart, TTL/key privacy/noeviction, IP spoof header, gateway 429 JSON/CORS/Retry-After, OPTIONS/catalog không bị ảnh hưởng. Không gửi mail thật; mailbox chỉ bật với profile fixture và URI/DB local được kiểm tra.
- 40 attempt cùng email qua hai API: **15 request vào xác thực trả 401, 25 trả 429**. Đây là email không tồn tại để kiểm chứng admission, không phải 15 login đúng mật khẩu.
- Burst 200 qua Nginx: **179 gateway 429 + 1 backend 429 + 20 credential 401**. Request bị chặn không được tính thành login thành công. Global token bucket cho phép refill trong bài nên không diễn giải capacity 20 là tối đa đúng 20 trong mọi khoảng một giây bất kỳ.
- **4 browser checks** bằng response fixture: login 429/503/network dừng role probing và OTP 429 giữ đúng bước/UI retry. **10 helper assertions** về lỗi auth, bao gồm giữ thông báo validation tại client thay vì báo lỗi kết nối; frontend production build đạt (còn cảnh báo chunk lớn đã có).
- Lần HTTP đầu dừng ở bước kiểm tra TTL vì helper đã xóa key trước phép kiểm tra; đã sửa test để tạo một admission rồi kiểm tra key. Lần browser đầu gặp hai input desktop/mobile, đã chọn input hiển thị. Giữ log first-attempt; đây là lỗi test harness, không bỏ qua lỗi sản phẩm.
- Fixture Redis outage không đụng Redis auth/catalog đang chạy thật. Dọn account và OTP fixture theo prefix riêng; không tạo/sửa OTP hoặc mật khẩu người dùng Atlas trong các test này.

Các tool: `tools/start-auth-rate-fixture.cjs`, `verify-auth-rate.cjs`, `verify-auth-rate-ui.cjs`. Báo cáo HTTP `work/auth-rate-validation/http-validation.json`, browser `browser-validation.json`. Rollback JAR cũ và metadata được lưu tại `work/auth-rate-validation/rollback/` trước khi cập nhật localhost.

## Quan sát vận hành

Backend xuất counter `miroir_auth_admission_total{action,outcome}` với outcome allowed/rejected/unavailable và label cố định. Không đưa email/IP vào metrics. Grafana HTTP status chỉ thấy 429 do backend trả; 429 bị chặn tại Nginx cần xem gateway access log `limit=REJECTED`, không kết luận toàn luồng không lỗi chỉ vì API 5xx=0.

Các phần production, chat/Socket.IO, RabbitMQ, CircuitBreaker/Bulkhead vẫn theo DEFERRED_WORK.md; không được mở lại trong đợt này.


## Trạng thái đã chạy và kiểm tra live

Đã cập nhật localhost:5003 → hai API 5101/5102, Atlas database miroir, frontend 5175. Artifact SHA256 B62D3C7D426B8C91C0DD3C2776728AE5DA732699041B9857B74D9B42B9DD6425. Cả hai container đã xác nhận bật AUTH_RATE_LIMIT_ENABLED=true, cùng auth Redis host.docker.internal:6381; JAR hash bên trong container khớp. Nginx -t đạt và effective config có đủ limit zones. Login + /me qua gateway và từng API đều 200 với tài khoản demo, không đổi password tài khoản chính. 9 live UI checks và 10 monitoring/security checks đạt. Không gửi OTP/email thật hay chạy burst trên Atlas trong đợt xác minh rate limit này.

Tổng hợp: [validation.json](../work/auth-rate-validation/validation.json), [HTTP](../work/auth-rate-validation/http-validation.json), [browser](../work/auth-rate-validation/browser-validation.json), [live auth](../work/auth-rate-validation/live-auth.json), [logs verify](../work/auth-rate-validation/full-verify.log). Đã dọn account/OTP fixture (còn 0 user test), dừng Mongo fixture và các container API fixture; giữ hai API thật, worker, hai Redis và monitoring.


Rà thông báo frontend tiếp theo: xem [AUTH_MESSAGE_HANDLING.md](AUTH_MESSAGE_HANDLING.md). Message backend được giữ nguyên văn, Retry-After hiển thị riêng; helper cũ hiện có 11 assertions và có thêm bộ test logic/browser mở rộng. Các số Java/HTTP ở trên thuộc đợt triển khai rate limit, không phải đã chạy lại trong đợt chỉ sửa FE này.

## Cập nhật: bỏ hạn mức tổng login

Login sử dụng Lua với một key subject; không tạo, đọc hoặc tiêu bucket global, kể cả key global cũ còn tồn tại. OTP vẫn dùng hai bucket nguyên tử. TTL, HMAC, Redis TIME, metric admission và fail-closed 503 giữ nguyên. Nginx vẫn áp dụng cùng zone IP cho API chung và các API login cũ. Kết quả mới lưu tại `work/login-selected-validation/`; các số liệu phía trên là lịch sử bản trước.
