# Miroir — kiểm chứng Nginx 5s / max_fails 3 (09/12/2026)

## Kết quả

Cấu hình mới đạt 733/2.000 login qua Nginx, so với 498/2.000 ở control cũ; chênh lệch 11.75 điểm phần trăm. Gọi trực tiếp hai API: old/B 2000/2.000, new/B 2000/2.000. Đọc cùng từng lượt lặp; hai lượt mỗi cấu hình chưa đủ để khẳng định cải thiện ổn định hoặc ý nghĩa thống kê.

| Cấu hình / đường đi | Thành công | Tỷ lệ thành công | p95 thành công (s) | HTTP status (0 = transport failure) |
| --- | ---: | ---: | ---: | --- |
| old/A | 498/2000 | 24.90% | 8.96 | {"0":82,"200":498,"502":1418,"504":2} |
| old/B | 2000/2000 | 100.00% | 25.18 | {"200":2000} |
| new/A | 733/2000 | 36.65% | 10.60 | {"0":82,"200":733,"502":1185} |
| new/B | 2000/2000 | 100.00% | 24.97 | {"200":2000} |

## Từng lượt

| Lượt | Thành công | Thất bại | p95 thành công (s) | Burst (s) | CPU host peak |
| --- | ---: | ---: | ---: | ---: | ---: |
| A1-old | 326/1.000 | 674 | 8.99 | 9.12 | 100% |
| B1-old | 1000/1.000 | 0 | 25.46 | 25.80 | 100% |
| A1-new | 324/1.000 | 676 | 8.70 | 8.88 | 100% |
| B1-new | 1000/1.000 | 0 | 25.00 | 25.32 | 100% |
| B2-new | 1000/1.000 | 0 | 24.95 | 25.28 | 100% |
| A2-new | 409/1.000 | 591 | 10.80 | 10.99 | 100% |
| B2-old | 1000/1.000 | 0 | 25.03 | 25.37 | 100% |
| A2-old | 172/1.000 | 828 | 4.88 | 4.94 | 100% |

## Thiết kế đối chứng

- Old: proxy_connect_timeout=2s, max_fails=1. New: 5s và 3. fail_timeout giữ 3s; read/send timeout 300s, next_upstream_tries 2, không bật non_idempotent.
- A: 1.000 POST qua gateway fixture 5001. B: 500 POST trực tiếp 5101 và 500 trực tiếp 5102, xen kẽ cùng vòng dispatch. Không client retry/ramp-up; deadline 90s.
- Cùng đúng 1.000 account/document/password hash BCrypt cost 12 trong cả 8 lượt, checksum trước/sau. Dữ liệu bài trước đã dọn nên chạy lại control cũ với cùng cohort mới thay vì so hai cohort khác nhau.
- Cùng JAR, ba JVM/PID, heap, DB/index; không thêm email index. Chỉ hai giá trị Nginx thay đổi. Reload và nginx -t/-T được xác nhận theo profile, thứ tự counterbalanced như bảng. 12 login warmup tuần tự trước mỗi lượt, cooldown 20s; không health polling trong burst.
- Mongo fixture local, load generator/Java/Docker trên cùng máy 12 logical CPU. Không tạo account hay chạy burst trên Atlas. Không đại diện kết quả production hoặc sustainable RPS.
- p95 chỉ tính login thành công, được tính từ raw requests (aggregate là pooled percentile). Khi request bị loại sớm, p95 thấp hơn không chứng minh nhanh hơn. HTTP 502 và NON_JSON_RESPONSE có thể cùng mô tả một request, không cộng đôi số lỗi.
- Nginx không nằm trên đường B; old/B và new/B là control độ biến động backend theo thời gian. Đổi đồng thời hai tham số không tách riêng hiệu ứng timeout với max_fails.

## Lỗi và phục hồi

- A1-old: HTTP={"0":41,"200":326,"502":631,"504":2}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":633}; upstream connect-timeout events=635, no-live-upstreams=631; recovery=10.94ms.
- B1-old: HTTP={"200":1000}, errors={}; upstream connect-timeout events=0, no-live-upstreams=0; recovery=9.01ms.
- A1-new: HTTP={"0":41,"200":324,"502":635}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":635}; upstream connect-timeout events=642, no-live-upstreams=637; recovery=1028.77ms.
- B1-new: HTTP={"200":1000}, errors={}; upstream connect-timeout events=0, no-live-upstreams=0; recovery=15.57ms.
- B2-new: HTTP={"200":1000}, errors={}; upstream connect-timeout events=0, no-live-upstreams=0; recovery=10.05ms.
- A2-new: HTTP={"0":41,"200":409,"502":550}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":550}; upstream connect-timeout events=551, no-live-upstreams=551; recovery=5.50ms.
- B2-old: HTTP={"200":1000}, errors={}; upstream connect-timeout events=0, no-live-upstreams=0; recovery=11.26ms.
- A2-old: HTTP={"0":41,"200":172,"502":787}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":787}; upstream connect-timeout events=790, no-live-upstreams=789; recovery=2046.65ms.

CPU bão hòa và latency trực tiếp còn cao; kết quả phân biệt đường ingress Nginx/Docker Desktop/host.docker.internal với localhost trực tiếp, chưa quy lỗi riêng binary Nginx hoặc riêng BCrypt. Chưa có CPU profile hay packet trace. Thay hai tham số không tự tăng năng lực CPU hoặc số login xử lý nhanh.

## Pilot và kiểm chứng tool

Pilot đầu lưu tại work/login-nginx-tuning/2026-12-09T09-36-36-966Z-3a7bacaa: A1-old có 118 thành công, 841 HTTP 502, 41 ECONNRESET; sau burst gateway health còn 502 trong khi API trực tiếp 200. Harness dừng vì yêu cầu health phục hồi ngay. Không gộp pilot thiếu các control vào aggregate.

Đã sửa bước sau tải: ghi health ngay sau burst rồi đợi phục hồi tối đa 30s, lưu từng lần kiểm tra. Không thay cách gửi request, deadline hay số liệu burst; áp dụng đều cho mọi case. Mỗi case trong bài hoàn chỉnh xác nhận token dùng được và ba health trả 200. Đã xóa 1000 account test, còn 0.

## Logs và chạy lại

- Tool: tools/login-ab.cjs với LOGIN_NGINX_TUNING=true; yêu cầu tools/start-distributed.ps1 -Fixture. Analyzer: tools/summarize-login-nginx-tuning.cjs.
- [comparison.json](../work/login-nginx-tuning/2026-12-09T09-39-00-850Z-7ba56b1c/comparison.json): checksum/config/các case/cleanup; mỗi thư mục case có requests.jsonl (1.000 dòng), report.json, resources.jsonl, monitor.log, nginx.log. Không ghi password/JWT.
- nginx-old.conf và nginx-new.conf là snapshot; runner.log và backend-api/worker logs lưu trong cùng run directory. results.csv dùng xem nhanh.
- Dataset SHA256: 0b0809682d52508f0dab41d3ff38b463e3ce3402ad5b86a0f1a88bd590d6db81.
- Artifact SHA256: 6a259457a93ed74bb1b186f548f105dba67d8616de0339e1c7cff347e498bdb7.
- Cấu hình cuối giữ 5s/max_fails 3 theo yêu cầu. Runtime live/UI được xác nhận riêng sau khi phục hồi Atlas, không tính vào load test.


## Kiểm tra cụm live sau bài đo

Đã phục hồi Atlas: gateway 5003, API 5101/5102 và worker 5103 đều health 200; JAR SHA256 giữ nguyên. Nginx -t đạt, -T xác nhận connect timeout 5s và max_fails 3 cho cả hai upstream. Frontend http://127.0.0.1:5175 đạt 9 kiểm tra UI/read-only API; không có JavaScript runtime error hoặc backend 5xx. Chat vẫn tắt. 1.000 account fixture đã dọn hết; Mongo fixture đã dừng. Không chạy lại toàn bộ Java suite vì không đổi Java/JAR. Bằng chứng live-frontend-results.json, live-start.log, nginx-live-effective.conf nằm cùng thư mục log.
