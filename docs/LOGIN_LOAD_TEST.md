# Miroir — burst 1.000 đăng nhập khách hàng (09/12/2026)

**Kết luận: lượt thử hoàn tất nhưng cấu hình hiện tại không đáp ứng được toàn bộ 1.000 login trong một burst.** Không thay đổi cấu hình timeout, thread pool, rate limit hoặc thuật toán mật khẩu để làm kết quả đẹp hơn.

## Cách đo

- 1.000 tài khoản khách hàng khác nhau, một POST /api/user-auth/login mỗi tài khoản, không retry phía client và không ramp-up.
- Tất cả request được tạo trong 78.00 ms trên một Node.js event loop; đây là một burst HTTP, không phải 1.000 Chrome hoặc thao tác chính xác cùng một nano giây.
- Đường đi: Node HTTP client → Nginx 5001 → hai API 5101/5102; một worker 5103 cùng chạy.
- MongoDB replica-set fixture localhost, Redis dùng chung; không dùng Atlas để tạo tài khoản hay chạy tải đăng nhập.
- BCrypt cost 12 theo luồng tạo mật khẩu Java hiện tại. Tài khoản test khác ID/email nhưng dùng chung một password/hash ngẫu nhiên trong lượt thử; không lưu password hoặc JWT vào log.
- Client deadline 90 giây, giống timeout frontend user API. Nginx connect timeout giữ nguyên 2 giây.
- Đã kiểm tra login thành công qua frontend 5174 bằng Chrome, đóng Chrome rồi chạy 5 login tuần tự làm preflight; các request này không nằm trong 1.000 request đo.
- Client, hai JVM, worker, Docker Desktop và Mongo fixture cùng máy development (12 logical CPU, 15.78 GiB RAM). Không suy rộng kết quả thành năng lực production/Atlas.

## Kết quả

| Chỉ số | Giá trị |
| --- | ---: |
| Request đo | 1.000 |
| Login thành công và có token đúng account | 179 |
| HTTP 502 | 780 |
| Transport error ECONNRESET | 41 |
| Tổng thất bại | 821 (82.10%) |
| Thời gian từ dispatch đến kết quả cuối | 5.88 giây |
| p50 của login thành công | 5.37 giây |
| p95 của login thành công | 5.66 giây |
| p99 của login thành công | 5.76 giây |
| Successful completions / thời gian burst | 30.45 request/giây |
| Thành công qua API 1 / API 2 | 89 / 90 |
| CPU máy cao nhất trong mẫu | 100% |

p95 chỉ tính trên 179 request thành công, không đại diện cho toàn bộ 1.000 người dùng. 30.45 request/giây là trung bình của burst này, không phải throughput duy trì hay mức tối đa.

Số login thành công tính từ đầu burst: sau 1s = 0, sau 5s = 51, sau 10s = 179. Các request còn lại đã lỗi, không phải còn đứng chờ đến 90 giây.

## Quan sát và chẩn đoán

- Log Nginx có 781 sự kiện timeout lúc kết nối upstream và 781 sự kiện no live upstreams. Đây là số log event, không phải số request login duy nhất; có probe health và cơ chế thử upstream khác của Nginx.
- Cấu hình hiện tại: proxy_connect_timeout 2s, max_fails=1, fail_timeout=3s. Một connect timeout có thể khiến một upstream tạm bị đánh dấu không khả dụng; khi cả hai bị đánh dấu, request mới lỗi tại gateway.
- CPU máy đạt 100%; BCrypt là phần tính toán CPU bắt buộc của login. Chưa có CPU profile/kernel trace để kết luận chính xác nguyên nhân sâu hơn của connect backlog/timeout.
- Không có log worker_connections are not enough hoặc too many open files trong lượt này; chưa có bằng chứng phải tăng worker_connections.
- Một health probe qua gateway trong lúc burst nhận 502. Sau burst gateway và hai API đều health 200, token được cấp xác minh qua /user-auth/me thành công; không quan sát tiến trình backend bị sập.
- Không thể kết luận hệ thống chỉ phục vụ tối đa 179 user, hoặc 1.000 login sẽ chạy tốt nếu chỉ tăng timeout. Muốn xác định ngưỡng và tách nguyên nhân cần các bài tăng tải/direct-API riêng.

## Bằng chứng và dọn dữ liệu

- report.json: cấu hình, baseline, thống kê, health, cleanup và resource summary.
- requests.jsonl: một dòng/request, không chứa password hoặc JWT.
- resources.jsonl: mẫu CPU/RAM/thread của các JVM và CPU host.
- nginx.log, backend-api-*.log: log fixture quanh bài test.
- Lượt preflight ban đầu dừng trước burst vì email fixture có chữ hoa trong timestamp; đã sửa về chữ thường theo normalization của login. Lượt này không được tính vào kết quả trên và đã dọn đủ tài khoản.
- Đã xóa 1000 tài khoản của lượt đo; còn 0. Không xóa tài khoản fixture có sẵn.
- Sau test đã phục hồi runtime Atlas qua gateway 5003 và frontend 5175; Mongo fixture và frontend test 5174 được dừng.

## Chạy lại

Cần Docker Desktop, fixture Mongo trên 27029, runtime được khởi động bằng tools/start-distributed.ps1 -Fixture, frontend-java 5174 trỏ API 5001 và Chrome. Sau đó chạy node tools/login-burst.cjs tại miroir-java. Script từ chối runtime không phải fixture và tự tạo/dọn tài khoản của chính lượt chạy. Không chạy đồng thời với bài khác đang sửa fixture hoặc ngắt Redis.

Báo cáo chi tiết: [report.json](../work/login-burst/2026-12-09T05-42-26-484Z-9006db33/report.json); [request log](../work/login-burst/2026-12-09T05-42-26-484Z-9006db33/requests.jsonl); [Nginx log](../work/login-burst/2026-12-09T05-42-26-484Z-9006db33/nginx.log).


Bổ sung phân tích 09/12/2026: kiểm tra read-only trên Atlas xác nhận `users` chưa có index email; query planner cho tìm email chọn LIMIT → COLLSCAN. Fixture của bài burst cũng không có index email. Đây là điểm cần tối ưu và kiểm chứng A/B, chưa được thay đổi index hay cấu hình Nginx. Bằng chứng: `work/login-index-audit.json`. CPU 100% và Nginx connect-timeout là quan sát, chưa phải profile chứng minh nguyên nhân duy nhất.
