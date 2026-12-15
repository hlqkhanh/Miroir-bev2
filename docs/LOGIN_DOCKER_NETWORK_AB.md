# Miroir — Nginx và hai API cùng Docker network (09/12/2026)

## Kết quả

Qua Nginx: native 1153/2.000 (57.65%), Docker cùng network 1918/2.000 (95.90%); chênh lệch 38.25 điểm phần trăm. Direct control: native 1999/2.000, Docker 2000/2.000. p95 thành công qua Nginx/Docker 28.14s. Đây là kết quả burst trên fixture development, chưa phải giới hạn production.

| Topology / đường gọi | Thành công | Tỷ lệ thành công | p95 thành công (s) | HTTP status (0 = transport error) |
| --- | ---: | ---: | ---: | --- |
| native/A | 1153/2000 | 57.65% | 24.89 | {"0":82,"200":1153,"502":765} |
| native/B | 1999/2000 | 99.95% | 27.17 | {"0":1,"200":1999} |
| docker/A | 1918/2000 | 95.90% | 28.14 | {"0":82,"200":1918} |
| docker/B | 2000/2000 | 100.00% | 30.82 | {"200":2000} |

| Lượt | Thành công | Thất bại | p95 thành công (s) | Burst (s) | Dispatch span (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| A1-native | 911/1.000 | 89 | 24.91 | 25.14 | 67.36 |
| B1-native | 1000/1.000 | 0 | 26.38 | 26.86 | 75.23 |
| B1-docker | 1000/1.000 | 0 | 29.19 | 29.48 | 79.98 |
| A1-docker | 959/1.000 | 41 | 27.62 | 27.90 | 53.23 |
| A2-docker | 959/1.000 | 41 | 28.46 | 28.80 | 50.56 |
| B2-docker | 1000/1.000 | 0 | 31.12 | 31.37 | 42.72 |
| B2-native | 999/1.000 | 1 | 27.59 | 27.96 | 66.54 |
| A2-native | 242/1.000 | 758 | 7.12 | 7.14 | 83.00 |

p95 chỉ tính nhóm thành công; không so p95 của nhóm bị loại nhiều với nhóm hoàn tất đủ như hai workload tương đương. Aggregate percentile được tính lại từ raw requests. Một HTTP 502 cũng có thể có NON_JSON_RESPONSE, không cộng hai mục thành hai request lỗi.

## Kiến trúc mới

Frontend 5175 → gateway 5003 → api-1:5101 / api-2:5102 trong cùng Compose bridge. Gateway không dùng host.docker.internal để gọi API nữa. Hai API vẫn publish localhost 5101/5102 cho Prometheus và direct control. MongoDB Atlas, Redis 6380 dùng chung; native worker 5103 riêng, không thuộc upstream. Chat/Socket.IO tiếp tục tắt.

- Compose overlay: deploy/distributed/compose.docker-api.yml; Nginx: deploy/distributed/nginx.docker-api.conf.
- Java Temurin 21.0.12.1+1, khớp bản native; image pin bằng digest. Cùng JAR 6a259457a93ed74bb1b186f548f105dba67d8616de0339e1c7cff347e498bdb7, -Xms64m/-Xmx512m, BCrypt cost 12; không bật virtual threads, thêm index hay đổi nghiệp vụ.
- Giữ connect timeout 5s, max_fails=3, fail_timeout=3s, read/send timeout 300s và upstream tries 2; khác Nginx config chỉ ở địa chỉ upstream.
- Launcher: tools/start-distributed.ps1 -DockerApi (thêm -Fixture cho DB local). tools/stop-distributed.ps1 tự đọc topology. Secrets API nằm trong env_file thuộc work/ đã gitignore, không đưa vào report hoặc image; khi khởi động lại launcher nạp backend/.env.

## Phương pháp

- Một cohort 1.000 account/email/hash, dùng lại đúng cùng document cho cả 8 lượt; checksum dataset/index kiểm tra trước/sau, JAR hash giữ nguyên. Dataset bài trước đã dọn nên tạo cohort mới và chạy lại native control.
- A=1.000 POST qua gateway fixture 5001. B=500 POST trực tiếp mỗi API, xen kẽ trong cùng dispatch loop; một request/account/case, không retry/ramp-up, deadline 90s.
- Thứ tự: A1-native → B1-native → B1-docker → A1-docker → A2-docker → B2-docker → B2-native → A2-native. Native control nằm trước và sau block Docker; trong mỗi topology có hai A và hai B. Chuyển topology restart process/JIT nhưng giữ DB/cohort/index; metadata PID/container được lưu riêng mỗi case.
- 12 warmup tuần tự trước mỗi case, cooldown 20s. Máy development chung generator/backend/Docker/Mongo fixture; không chạy tải trên Atlas. Thời gian burst không tính startup/warmup/cooldown.
- Dataset SHA256 8aec1f2089573b582357894d9854b1a168624e7993941e663940dd5cb3bf6a53; index SHA256 2f78a63708f1f8d8e2bd402c9164ac837255780db17871eff6ec32ff8d40d3ce. Không có email index như control cũ.

## Lỗi và phục hồi

- A1-native: status={"0":41,"200":911,"502":48}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":48}; upstream-timeout events=49, no-live-upstreams=48, connection-limit=0, recovery=12.30ms; gateway login access-log statuses={"200":911,"502":48}.
- B1-native: status={"200":1000}, errors={}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=6.64ms; gateway login access-log statuses={}.
- B1-docker: status={"200":1000}, errors={}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=7.83ms; gateway login access-log statuses={}.
- A1-docker: status={"0":41,"200":959}, errors={"ECONNRESET":41}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=6.65ms; gateway login access-log statuses={"200":959}.
- A2-docker: status={"0":41,"200":959}, errors={"ECONNRESET":41}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=7.27ms; gateway login access-log statuses={"200":959}.
- B2-docker: status={"200":1000}, errors={}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=5.01ms; gateway login access-log statuses={}.
- B2-native: status={"0":1,"200":999}, errors={"EADDRINUSE":1}; upstream-timeout events=0, no-live-upstreams=0, connection-limit=0, recovery=9.65ms; gateway login access-log statuses={}.
- A2-native: status={"0":41,"200":242,"502":717}, errors={"ECONNRESET":41,"NON_JSON_RESPONSE":717}; upstream-timeout events=722, no-live-upstreams=721, connection-limit=0, recovery=3042.15ms; gateway login access-log statuses={"200":242,"502":717}.

ECONNRESET là lỗi transport không nhận được HTTP response; chưa xác định chính xác thành phần gửi reset bằng packet trace. Nếu không còn upstream connect timeout/502 nhưng vẫn còn reset, phải ghi là cải thiện đường upstream, chưa đạt 1.000/1.000 thành công qua gateway. Không retry để che lỗi. Các lượt trực tiếp và qua Nginx đều có p95 cao thì vẫn còn bài toán thời gian xử lý xác thực.

B2-native có một lỗi EADDRINUSE phát sinh ở socket của load generator; 999 login có HTTP 200, một attempt không có HTTP response. Không gọi đây là một HTTP/backend failure. Giữ nguyên attempt trong mẫu số, không chạy bù để loại bỏ lỗi. Với cooldown 20s, tài nguyên socket/TIME_WAIT và các tiến trình chung máy vẫn là giới hạn của bài development này.

Mỗi case kiểm tra token phát hành dùng được và health gateway/hai API phục hồi 200. Đã dọn 1000 account test, còn 0.

## Giới hạn diễn giải

- Native Windows JVMs versus Linux containers: topology, operating system and Docker VM scheduling change together; this does not isolate the Nginx binary.
- Same Java 21.0.12.1 build family, application JAR, heap, BCrypt cost and dataset; container APIs have 1 GiB memory limit each, no explicit CPU quota. Docker VM has 12 vCPU / approximately 7.65 GiB shared memory.
- Native control B uses Windows localhost. Docker control B still traverses published Docker ports, while Docker A reaches API service names on the internal bridge.
- The Windows load generator still reaches Nginx through a published Docker Desktop port; moving upstreams onto the bridge does not remove the client-to-gateway host/VM boundary.
- Fixture URI host changes from 127.0.0.1 to host.docker.internal, directConnection=true and database remain identical. docker-fixture profile is used for API fixture transport; login code does not branch on it. Native worker retains test profile. No provider calls in load cases.
- Health probes only before/after measured bursts; Docker daemon healthcheck remains enabled in both topologies. Cold-start/JIT, OS scheduling, generator and monitoring overhead remain sources of variation.
- No Atlas burst, sustained-RPS test, production sizing or Java application change. Two successful bursts do not establish maximum capacity.
- B2-native includes one client-side EADDRINUSE attempt (no HTTP response), recorded as a failed attempt rather than a backend HTTP failure; local generator/socket resource limits affect this experiment.

CPU host Windows từ Get-CimInstance và docker stats của VM/container có phạm vi/cách tính khác nhau; không so trực tiếp phần trăm như cùng một phép đo. resources.jsonl giữ raw samples, Docker API không có PID Windows nên không có Windows JVM working-set/thread samples. Chưa dùng benchmark này để khẳng định OS nào nhanh hơn hay Nginx tự tăng CPU xử lý login.

## Bằng chứng và chạy lại

- [comparison.json](../work/login-network-ab/2026-12-09T11-05-47-390Z-f34162ce/comparison.json), [runner.log](../work/login-network-ab/2026-12-09T11-05-47-390Z-f34162ce/runner.log), [results.csv](../work/login-network-ab/2026-12-09T11-05-47-390Z-f34162ce/results.csv).
- Mỗi case có requests.jsonl 1.000 dòng, report.json, resources.jsonl, monitor.log, nginx.log. Không lưu mật khẩu hoặc JWT. Logs startup/stop và logs API/worker theo từng lần đổi topology cũng nằm trong run directory.
- tools/login-ab.cjs: LOGIN_NETWORK_COMPARE=true, LOGIN_NGINX_TUNING=false; bắt đầu bằng native fixture (tools/start-distributed.ps1 -Fixture). Cuối bài tự giữ Docker topology. Analyzer: tools/summarize-login-network-ab.cjs.
- Preflight đầu bị guard chặn do launcher chưa ghi xong native metadata; chưa tạo account/chưa gửi burst, log tại work/login-network-setup/preflight-guard.log. Không tính vào kết quả.
- Kiểm tra live sau khi phục hồi Atlas được lưu riêng, không cộng vào 8.000 login đo tải.


## Xác nhận cuối sau triển khai

- 6 kiểm tra fixture topology đạt: cùng bridge/DNS, hash JAR và Java version khớp, round robin, catalog/auth contract, API 1 dừng thì 12/12 GET chuyển sang API 2, API 1 khởi động lại và tham gia upstream. Một số GET failover mất khoảng 5,01s; không cam kết chuyển tức thì.
- Lần kiểm tra failover đầu dùng deadline 5s bằng connect timeout 5s nên tool timeout trước khi Nginx có thể trả fallback; log được giữ tại topology-validation-first-attempt.log. Đã đổi riêng probe deadline thành 15s, lưu 12 latency thực tế; không đổi Nginx, backend hay kết quả load.
- Live Atlas: gateway 5003, hai API Docker 5101/5102 và native worker 5103 health 200; Nginx -t đạt, upstream api-1/api-2 cùng bridge, JAR SHA256 giữ nguyên.
- 9 live frontend checks đạt trên http://127.0.0.1:5175; không có JavaScript runtime errors/backend 5xx. 10 monitoring/security checks đạt, cả hai API được Prometheus scrape, Grafana datasource/dashboard hoạt động.
- Đã dọn 1.000 account fixture (còn 0), dừng Mongo fixture; không đổi Atlas schema/index, không gọi provider trả phí. Giữ chat/Socket.IO tắt. Không chạy lại Maven suite vì không sửa Java/JAR; số Java/E2E cũ trong các tài liệu là bằng chứng lịch sử.
- Bằng chứng bổ sung: topology-validation.json, network-evidence.json, live-runtime.json, nginx-live-effective.conf, live-frontend-results.json và live-monitoring-check.log trong run directory.
