# Miroir — 1.000 login qua Nginx, có xác nhận Grafana (09/12/2026)

Luồng đo: 1.000 HTTP POST → Nginx localhost:5001 → api-1:5101/api-2:5102 trong cùng Docker network → Mongo fixture local. Prometheus job miroir-api thu metrics từ host.docker.internal:5101 và :5102, đúng hai API của bài đo. Không load Atlas, chưa triển khai rate limit.

## So sánh với lượt trước

| Chỉ số | Trước: fixture riêng 5201/5202 | Lần này: API được Grafana theo dõi 5101/5102 |
| --- | ---: | ---: |
| Login thành công | 959/1.000 | 959/1.000 |
| Thất bại | 41 | 41 |
| p95 client nhóm thành công | 29.47s | 30.94s |
| Thời gian burst | 29.81s | 31.38s |
| HTTP 502 | 0 | 0 |
| ECONNRESET | 41 | 41 |

Giữ cùng JAR 6a259457a93ed74bb1b186f548f105dba67d8616de0339e1c7cff347e498bdb7, Java 21.0.12.1, heap 64/512 MB, BCrypt cost 12, Nginx connect 5s/max_fails 3, index không đổi. Cohort mới, startup/JIT/OS và topology test/live chạy song song khác lượt trước; đây là lượt đo lại để quan sát, không phải A/B chỉ đổi một biến hoặc kết luận tăng/giảm hiệu năng ổn định. Một burst, không retry/ramp-up, deadline 90s, không phải 1.000 browser hoặc sustainable RPS.

## Bằng chứng Prometheus/Grafana

- Cả hai target UP trước tải; sau tải chờ từng target có lastScrape mới hơn thời điểm burst kết thúc rồi mới khôi phục live.
- Counter login tăng 971; Prometheus đã lưu 971 login trong counter hiện tại. Bao gồm 959 login burst thành công + 12 warmup, không cộng warmup vào 1.000 attempt đo.
- 41 ECONNRESET không xuất hiện trong counter API; Grafana HTTP 5xx=0 không có nghĩa mọi request từ client đều thành công. API dashboard không đo trực tiếp lỗi ở Nginx/client.
- Query throughput login 1m có dữ liệu >0, peak mẫu 13.51 req/s. Dashboard dùng cửa sổ rate theo độ phân giải nên giá trị hiển thị có thể khác; request rate này tính request hoàn tất, không phải số request đang cùng xử lý hoặc số request phát ra trong vòng dispatch.
- p95 Grafana là histogram phía backend, không phải p95 từ client. Client tính cả thời gian kết nối/chờ trước khi backend xử lý; histogram còn có sai số bucket.
- Đã đăng nhập Grafana bằng session kiểm tra, render dashboard và thấy legend POST /api/user-auth/login; ảnh grafana-login.png lưu cùng run. Không ghi credentials vào report.
- [Mở Grafana đúng khoảng bài đo](http://localhost:3000/d/miroir-api/miroir-api?from=1796820868500&to=1796820976415&timezone=browser). Khoảng giờ Việt Nam có trong ảnh; dùng link tuyệt đối này thay vì Last 5 minutes nếu xem muộn.

## Logs

[comparison.json](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/comparison.json), [observation.json](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/observation.json), [raw requests](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/A1-repeat/requests.jsonl), [ảnh Grafana](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/grafana-login.png). Có runner/backend/nginx/resources logs trong cùng thư mục; không lưu password/JWT của account tải. Đã xóa 1000 account tải, còn 0.

Frontend vẫn gọi gateway Atlas 5003. Khi tạm chuyển cụm này thành fixture gateway 5001, frontend 5003 bị ERR_CONNECTION_REFUSED; thông báo Invalid email or password trên UI không phản ánh lỗi kết nối chính xác. Sau đo khôi phục Atlas 5003 và xác minh lại tài khoản demo; không thay mật khẩu của người dùng.
