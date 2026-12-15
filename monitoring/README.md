# Giám sát Miroir: Prometheus, Grafana và MongoDB

Thiết kế tham khảo `DDD-tipjavascript/xxxx.com-18-06-26/environment`: Actuator xuất metrics, Prometheus thu thập, Grafana hiển thị dashboard được provision bằng file. Phần MySQL exporter của source bán vé được thay bằng MongoDB client metrics và MongoDB exporter tùy chọn. Không cần thêm Redis hay MySQL vào Miroir.

## Đang chạy trên máy này

| Thành phần | Địa chỉ | Phạm vi |
| --- | --- | --- |
| Grafana | http://localhost:3000 | Folder **Miroir**, ba dashboard có sẵn |
| Prometheus | http://localhost:9090 | Targets, truy vấn PromQL, trạng thái cảnh báo |
| Backend phục vụ frontend | http://127.0.0.1:5003/api | Bản Java có instrumentation, dùng cấu hình Atlas cũ |
| Metrics backend | http://127.0.0.1:5003/actuator/prometheus | Cần token riêng, Prometheus đã cấu hình token |
| Frontend-java | http://127.0.0.1:5175 | API 5003, Socket.IO 5004 |

**Prometheus hiện thu metrics từ chính backend 5003 mà frontend-java sử dụng.** Bản kiểm tra 5017 và management 5010 đã dừng theo yêu cầu. Worker và tạo index vẫn tắt như trước khi chuyển; không thay schema, bật profiler, đổi gói Atlas hoặc cấp quyền database. Các thao tác đọc trang sản phẩm vẫn tạo telemetry product_view theo nghiệp vụ có sẵn.

Grafana đăng nhập bằng user `admin`. Mật khẩu ngẫu nhiên được tạo tại `monitoring/secrets/grafana_admin_password`; đọc bằng:

```powershell
Get-Content ./monitoring/secrets/grafana_admin_password
```

Token scrape nằm trong `monitoring/secrets/metrics_token`, tách biệt JWT và mật khẩu MongoDB. Các file secret/target/env thực tế được ignore. Không đổi mật khẩu Grafana bằng cách sửa file sau khi volume đã được khởi tạo; hãy đổi trong Grafana vì mật khẩu bootstrap chỉ áp dụng lần đầu.

## Luồng dữ liệu

```text
Request HTTP → Spring MVC / Micrometer → HTTP count, error, latency histogram
Use case → MongoStore / MongoTemplate → MongoClient đã gắn listener
                                    → command duration/status + pool gauges

Prometheus → GET /actuator/prometheus + token → lưu time series
Grafana → truy vấn Prometheus → dashboard API/JVM và MongoDB application

MongoDB tự host → mongodb-exporter (tùy chọn) → Prometheus → dashboard server
```

- **API & JVM:** request/giây, HTTP status, tỷ lệ 5xx, p95 từng route, heap, CPU process, GC và thread. Route dùng template như `/{id}`, không tạo nhãn theo ID khách hàng. Counter là từ khi process khởi động; rate/p95 là giá trị tính theo cửa sổ thời gian.
- **MongoDB application:** số lệnh, thời gian trung bình/p95, lỗi theo command/collection, số kết nối và số thread đang đợi. Đo đúng client được các repository dùng; không chỉ đo một MongoClient tự tạo riêng để làm đẹp dashboard. Không thu nội dung document, query hay mật khẩu. Một command có thể tương ứng một batch, không đồng nghĩa toàn bộ thời gian repository.
- **MongoDB server (optional):** kết nối máy chủ, resident memory, operations, storage theo database, sức khỏe replica member và replication lag. Mặc định không bật exporter. `No data` ở dashboard này là đúng khi chưa có nguồn server metrics.

Với Atlas Free/Flex hoặc chưa rõ gói, đã xác nhận được **application metrics**. Tích hợp Prometheus gốc của Atlas chỉ hỗ trợ M10+, cần cấu hình riêng trong Atlas; không dùng URI database thay cho credential Prometheus integration. CPU/RAM/disk/replication của Atlas chưa được xác nhận trong bộ này. Có thể xem số liệu Atlas cho phép trong giao diện Atlas hiện tại.

## Khởi tạo lại trên máy khác

Yêu cầu Docker Desktop chạy Linux containers, Java 21 và backend đã build.

```powershell
./monitoring/monitor.ps1 Init
./monitoring/monitor.ps1 SetTarget -Target host.docker.internal:5003
./monitoring/monitor.ps1 Up
```

`Init` tạo secret ngẫu nhiên và các file discovery nếu chưa có, không ghi đè secret cũ. Image được ghim phiên bản; Prometheus giữ dữ liệu tối đa 7 ngày / 2 GB. Prometheus và Grafana chỉ publish cổng UI lên `127.0.0.1`.

Backend phải chạy **bản build mới** để có metrics. `run.ps1` và `tools/start-live-check.ps1` tự nạp token đã tạo nếu `MIROIR_METRICS_TOKEN` chưa được đặt. Khi chạy từ IntelliJ, đặt biến này từ file secret trong cấu hình Run, hoặc dùng launcher đã có; không cần sửa controller nghiệp vụ.

Để giám sát instance đang phục vụ frontend, khởi động lại instance đó bằng bản mới qua launcher phù hợp, rồi đổi target về cổng của instance đó. Nếu đặt `MANAGEMENT_PORT`, scrape cổng management thay vì cổng API. Không chuyển frontend sang bản kiểm tra chỉ để lấy metrics. Các thay đổi response/API của những đợt refactor trước cần dùng đúng `frontend-java` tương ứng khi thay runtime cũ. Máy hiện tại đã chuyển sang bản mới; file local `frontend-java/.env.local` giữ API 5003 và Socket.IO 5004 khi chạy lại Vite.

Chỉ khi cần chẩn đoán bằng một bản song song khác (không phải cấu hình đang chạy hiện tại):

```powershell
node ./tools/start-monitoring-check.cjs --live
./monitoring/monitor.ps1 SetTarget -Target host.docker.internal:5010
```

Launcher chỉ quản lý process nó tạo. Để dừng bản song song, tạo file `work/monitoring-runtime/stop`; nó không dừng backend 5003. Trước khi chạy lại launcher, xác nhận process cũ đã dừng và đổi tên file stop cũ. Log và metadata process nằm trong `work/monitoring-*`.

## Bật MongoDB exporter cho Mongo tự host

Chuẩn bị user monitoring riêng với quyền `clusterMonitor` trên `admin` và quyền đọc metadata cần thiết trên `local` theo tài liệu exporter. Ghi URI vào file local `monitoring/mongodb-exporter.env`:

```dotenv
MONGODB_URI=mongodb://monitoring:URL_ENCODED_PASSWORD@host.docker.internal:27017/admin?authSource=admin
```

Sau đó:

```powershell
./monitoring/monitor.ps1 EnableMongo
./monitoring/monitor.ps1 Check
./monitoring/monitor.ps1 DisableMongo
```

Exporter chỉ mở cổng bên trong Docker network. Không bật profiler hoặc `collect-all`; chỉ dùng diagnostic data, replica status và database stats. Đã thử exporter trên MongoDB replica set **local**, kiểm tra dữ liệu cho mọi panel server, rồi dừng và xóa URI test khỏi file. Kết quả này không phải xác nhận quyền exporter trên Atlas.

## Kiểm tra và vận hành

```powershell
./monitoring/monitor.ps1 Status
./monitoring/monitor.ps1 Check
node ./tools/verify-monitoring.cjs
```

`Check` kiểm tra config, bảy rule cảnh báo và bốn test rule bằng promtool. Script Node kiểm tra runtime 5003: token đúng/sai, health không lộ chi tiết, chặn endpoint nhạy cảm, không dùng token metrics để vào API shop, giữ response catalog, metrics thực tế được lưu, datasource Grafana và mọi biểu thức dashboard. Thêm `--with-exporter` chỉ khi đang bật exporter local.

Các rule gồm API down, tỷ lệ 5xx cao, p95 cao, heap cao, Mongo command lỗi, đợi connection pool và Mongo server down khi exporter được bật. Trạng thái pending/firing xem tại **Prometheus → Alerts**. Chưa cấu hình Alertmanager/email/Slack; không có thông báo gửi ra ngoài. Điều chỉnh threshold theo tải và SLO thực tế, đặc biệt endpoint AI có thể chậm hơn CRUD.

Dashboard refresh 15 giây. Khi đổi target, file discovery cập nhật trong khoảng 15 giây; series cũ có thể còn xuất hiện trong cửa sổ lịch sử. Không có traffic thì rate/p95 có thể không có dữ liệu. Đây là metrics tổng hợp, không phải hệ thống lưu log từng request hay distributed tracing.

```powershell
./monitoring/monitor.ps1 Down
```

Lệnh trên dừng stack, giữ volume lịch sử; không xóa database nghiệp vụ. Bản backend song song phải dừng riêng như mô tả trên.

## Tài liệu tham khảo

- [Spring Boot metrics và MongoDB command/pool instrumentation](https://docs.spring.io/spring-boot/reference/actuator/metrics.html)
- [Grafana provisioning](https://grafana.com/docs/grafana/latest/administration/provisioning/)
- [Percona MongoDB exporter](https://github.com/percona/mongodb_exporter)
- [Atlas Prometheus integration và giới hạn gói](https://www.mongodb.com/docs/atlas/tutorial/prometheus-integration/)

Kết quả đã chạy: `work/monitoring-validation.json`, `work/monitoring-java-verify.log`, `work/monitoring-config-check.log`, `work/monitoring-smoke.log` và ảnh `work/monitoring-screenshots/`.

## Kết quả chuyển sang backend 5003

Đã chuyển frontend-java 5175 sang API/metrics 5003 và Socket.IO 5004, dừng 5017/5010. Đã kiểm tra 2.129 test Java, 22 test frontend, 42 nhóm E2E nghiệp vụ trên database local, 9 kiểm tra giao diện với Atlas thật và 10 kiểm tra giám sát. E2E local có fixture estimatedFitMeasurements để kiểm tra cả giỏ hàng/checkout. Kiểm tra schema trực tiếp trên Atlas bao phủ 20 trang catalog và 1.230 sản phẩm, không ghi telemetry trong bước probe.

Đã bổ sung các DTO metadata sản phẩm/biến thể đang tồn tại trong dữ liệu cũ, gồm số đo tham khảo và metadata enrichment; giữ phân biệt thiếu/null. Pipeline catalog bỏ vector embedding khỏi working set trước khi sort, khắc phục lỗi giới hạn RAM khi phân trang; không sửa vector lưu trong DB hoặc cách xếp thứ tự. Các lượt mở trang sản phẩm trên frontend vẫn tạo product_view theo luồng cũ.

Chi tiết hash artifact, scope kiểm thử, log và vị trí bản sao rollback: `work/monitoring-cutover-validation.json`.
