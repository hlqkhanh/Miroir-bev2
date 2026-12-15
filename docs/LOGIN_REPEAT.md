# Miroir — chạy lại một burst 1.000 login (09/12/2026)

- Topology: Nginx + hai API cùng Docker network, worker riêng; Mongo fixture local. Chưa triển khai rate limit login/OTP.
- JAR 6a259457a93ed74bb1b186f548f105dba67d8616de0339e1c7cff347e498bdb7; khớp đợt Docker A/B trước. Java 21.0.12.1, heap 64/512 MB, BCrypt cost 12, Nginx connect 5s/max_fails 3/fail_timeout 3s, index giữ nguyên.
- 1.000 tài khoản test riêng, cùng một password/hash ngẫu nhiên (không lưu credentials/JWT); một POST/tài khoản, không client retry/ramp-up, deadline 90s. Đây là HTTP burst, không phải 1.000 browser hoặc bài chạy liên tục.
- 12 warmup tuần tự trước burst, không tính trong số đo; API được khởi động lại trước bài. Lịch sử JIT/cache/OS và cohort không trùng hoàn toàn với đợt trước; không coi là phép đối chứng cùng dataset giữa hai ngày/lượt độc lập.
- Cụm live tạm được chuyển sang fixture trong bài đo và được khôi phục sau đó.

| Chỉ số | Kết quả |
| --- | ---: |
| Thành công | 959/1.000 |
| Thất bại | 41 (4.10%) |
| p50 nhóm thành công | 21.15s |
| p95 nhóm thành công | 30.94s |
| Thời gian cả burst | 31.38s |
| Khoảng dispatch 1.000 request | 61.46ms |

- HTTP statuses: {"0":41,"200":959} (0 = không nhận HTTP response).
- Transport/parse errors: {"ECONNRESET":41}. NON_JSON_RESPONSE có thể trùng HTTP 502, không cộng đôi số request lỗi.
- Nginx upstream timeout=0, no-live-upstreams=0, connection-limit events=0.
- API instance counts: {"unknown":41,"api-1":479,"api-2":480}. Token phát hành đã kiểm tra dùng được; health gateway/hai API sau burst đều 200.
- Đợt trước hai lượt Docker qua Nginx đều 959/1.000, p95 lần lượt 27,62s và 28,46s. Kết quả này là một lượt đo lại, không xác định sustainable RPS hay công suất tối đa/production.
- Đã dọn 1000 account test, còn 0. Dataset SHA256 3c0a7e18cf9a93908e8a11c05f9b328b5fe7a66e84f80a0ff10d569fe40fa257. Dữ liệu Atlas không được dùng làm đích load.

Logs: [comparison.json](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/comparison.json), [raw requests](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/A1-repeat/requests.jsonl), [runner.log](../work/login-repeat/2026-12-09T12-55-06-785Z-548a90e7/runner.log); cùng thư mục có backend logs và monitor/resources/nginx logs trong A1-repeat.

Chạy lại: khởi động fixture bằng tools/start-distributed.ps1 -Fixture -DockerApi, sau đó LOGIN_REPEAT_ONLY=true với LOGIN_NETWORK_COMPARE=false và LOGIN_NGINX_TUNING=false; chạy node tools/login-ab.cjs. Với fixture chạy song song, LOGIN_RUNTIME_FILE trỏ metadata riêng của fixture; compose snapshot và cổng được ghi trong runtime của comparison.json. Tool từ chối live/Atlas runtime.
