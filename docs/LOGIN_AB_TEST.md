# Miroir — so sánh login A/B (09/12/2026)

## Kết luận

Hai lượt B đều đăng nhập đủ 1.000/1.000 trong deadline 90s, trong khi A có tổng 1206/2000 thất bại. Bằng chứng này đặt phần lỗi bổ sung ở đường Nginx/Docker Desktop → Windows host → API. Backend có thể xử lý dần đủ burst này khi đi trực tiếp, nhưng CPU vẫn bão hòa và latency còn cao. Chưa thể quy mọi lỗi cho riêng binary Nginx hoặc khẳng định đổi một timeout sẽ sửa được tất cả.

## Thiết kế bài đo

- A: 1.000 POST login qua Nginx gateway 5001; Nginx phân phối tới hai API.
- B: 500 POST trực tiếp 5101 và 500 trực tiếp 5102, xen kẽ trong cùng vòng dispatch.
- Hai vòng counterbalanced: A1 → B1 → B2 → A2. Nghỉ 20 giây giữa các lượt, cùng 12 login warmup tuần tự qua ba target trước mỗi lượt. Không gửi health poll trong burst; health chỉ kiểm tra trước/sau.
- Cùng đúng 1.000 account/customer document, email, password/hash ngẫu nhiên, BCrypt cost 12, database và index. Login không thay đổi account document. Checksum dữ liệu được xác nhận trước/sau từng lượt.
- Cùng ba JVM, PID, artifact, heap và cấu hình Nginx; tool kiểm tra hash JAR/Nginx config và index definitions trước từng lượt.
- Không thêm email index hoặc đổi timeout. Fixture hiện không có index email, như Atlas đã kiểm tra trước đó.
- Client deadline 90s, không retry phía client, không ramp-up. Không phải 1.000 browser. Nginx vẫn giữ failover kết nối theo cấu hình cũ; đó không phải retry của load client.
- Một Node HTTP generator trên cùng máy với backend, Docker và Mongo fixture (12 logical CPU). MongoDB localhost replica set; không tạo account hoặc chạy load trên Atlas.
- Frontend/live runtime được phục hồi sau bài thử. 12 warmup mỗi lượt và các health/token probes không được tính trong 1.000 request đo.

## Kết quả từng lượt

| Lượt | Đường đi | Login thành công | Thất bại | p95 nhóm thành công | Thời gian burst | Dispatch span | CPU host peak |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| A1 | Nginx | 575/1.000 | 425 | 15.94s | 16.05s | 86.21 ms | 100% |
| B1 | 500 trực tiếp mỗi API | 1000/1.000 | 0 | 25.86s | 26.34s | 84.13 ms | 100% |
| B2 | 500 trực tiếp mỗi API | 1000/1.000 | 0 | 28.74s | 29.89s | 89.66 ms | 100% |
| A2 | Nginx | 219/1.000 | 781 | 6.66s | 6.86s | 57.96 ms | 100% |

Tổng hai lần đo mỗi mode: A 794/2000 thành công (39.70%); B 2000/2000 thành công (100.00%). Đây là 1.000 account được dùng lại cho mỗi lượt, không phải 4.000 account khác nhau.

**p95 A chỉ tính nhóm thành công.** Các request bị loại sớm làm A xử lý ít công việc hơn B; p95 A thấp hơn không chứng minh gateway nhanh hơn. Latency giữa hai mode không so sánh như hai bài cùng số authentication hoàn tất. Đây là burst, không phải kết luận sustainable RPS hoặc ngưỡng user tối đa.

## Kết nối, lỗi và bằng chứng

- A1: HTTP status {"0":41,"200":575,"502":382,"504":2}; transport/parse errors {"ECONNRESET":41,"NON_JSON_RESPONSE":384}; log upstream connect timeout=386, no live upstreams=383.
- B1: HTTP status {"200":1000}; transport/parse errors {}; log upstream connect timeout=0, no live upstreams=0.
- B2: HTTP status {"200":1000}; transport/parse errors {}; log upstream connect timeout=0, no live upstreams=0.
- A2: HTTP status {"0":41,"200":219,"502":740}; transport/parse errors {"ECONNRESET":41,"NON_JSON_RESPONSE":740}; log upstream connect timeout=741, no live upstreams=740.

- B1: client TCP-connect p95 khoảng 2005.01 ms; 94/1.000 connection callback sau 2 giây.
- B2: client TCP-connect p95 khoảng 2771.71 ms; 478/1.000 connection callback sau 2 giây.

Client connect callback đo cả scheduling của Node/OS, không phải packet trace hoặc chính xác thời gian connect của Nginx upstream. Tuy vậy, các kết nối trực tiếp mất hơn 2s cho thấy timeout 2s ở đường gateway cần được kiểm chứng trong bài tối ưu riêng. Qua Nginx còn thêm Docker bridge và host.docker.internal.

Nginx hiện dùng proxy_connect_timeout=2s, max_fails=1, fail_timeout=3s. Connect timeout có thể tạm đánh dấu upstream không khả dụng; khi cả hai bị đánh dấu thì có no live upstreams. Không thay đổi cấu hình này trong bài A/B.

## Những gì chưa kết luận

- Chưa tách được Nginx process với Docker bridge/Windows connector backlog; muốn tách tiếp cần kiểm tra một đường triển khai cùng network hoặc bài chỉ thay từng cấu hình.
- Chưa CPU profile BCrypt hoặc tách chi phí MongoDB/OS; CPU 100% là quan sát, không phải attribution tuyệt đối.
- Hai API trên cùng máy chia sẻ CPU; thêm JVM trên cùng máy không đồng nghĩa thêm năng lực CPU.
- Backend hoàn thành 1.000 login trong deadline không có nghĩa 1.000 người đều nhận kết quả nhanh; p95 B trong bảng vẫn là thời gian người dùng phải chờ.
- Không dùng kết quả này thay benchmark Atlas/production; index email vẫn cần tối ưu và đo riêng sau.

## Logs và tính tái lập

- comparison.json: cấu hình, checksum, kết quả bốn lượt, aggregate và cleanup.
- Mỗi thư mục A1/B1/B2/A2 có requests.jsonl (1.000 dòng), report.json, resources.jsonl, monitor.log và nginx.log.
- nginx.conf: snapshot nguyên cấu hình; backend-api-*.log và backend-worker-*.log: log fixture.
- Không lưu password/JWT; chỉ token validation boolean. Đã xóa 1000 account của lượt đo, còn 0; không sửa account fixture cũ.
- Tool: tools/login-ab.cjs, tools/monitor-login-burst.ps1. Cần fixture gateway 5001 được mở bằng tools/start-distributed.ps1 -Fixture. Script từ chối runtime không phải local fixture.
- Dataset SHA256: 611b253fefa3b123a777c10a541f11d77928452277360fbe581fb5fae0300028.
- Artifact SHA256: 6a259457a93ed74bb1b186f548f105dba67d8616de0339e1c7cff347e498bdb7.

## Hướng tối ưu tiếp theo (chưa thực hiện)

1. Đo riêng sau khi bổ sung index email phù hợp và xác nhận IXSCAN; giữ nguyên bộ A/B làm control.
2. Thử thay đổi timeout/fail policy ở ingress theo từng bước, kiểm chứng cả phục hồi khi API thực sự dừng.
3. Điều tra khả năng nhận kết nối/backlog và đường Docker Desktop/Windows; so sánh với backend/Nginx cùng network khi cần.
4. Profile CPU và thiết kế concurrency/queue xác thực có giới hạn, tách tài nguyên API khác. Nếu cần 1.000 login nhanh hơn nhiều, đo nhu cầu CPU rồi tăng tài nguyên thật.

[Comparison JSON](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/comparison.json) · [A1 raw requests](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/A1/requests.jsonl) · [B1 raw requests](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/B1/requests.jsonl) · [B2 raw requests](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/B2/requests.jsonl) · [A2 raw requests](../work/login-ab/2026-12-09T09-21-04-965Z-03aedbe7/A2/requests.jsonl).

Sau bài A/B đã khôi phục cụm Atlas: frontend 5175, gateway 5003, hai API và một worker; 9 kiểm tra frontend live đạt. Mongo fixture đã dừng, 1.000 account của lượt đo đã dọn hết. Không áp dụng tối ưu ứng dụng/index/timeout trong đợt này.
