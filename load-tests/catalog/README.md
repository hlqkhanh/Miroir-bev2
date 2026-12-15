# Đo chịu tải catalog bằng k6

## So sánh cache tắt/bật trên cùng artifact

Kết quả đã chạy: [báo cáo Redis ngày 07/12/2026](reports/catalog-redis-2026-12-07.md), gồm A/B cùng JAR, so sánh lịch sử, chi tiết sản phẩm, tài nguyên và xác nhận frontend/monitoring sau tải.

```powershell
node load-tests/catalog/compare-cache.cjs
node load-tests/catalog/report-cache-comparison.cjs
```

Runner A/B giữ cùng JAR, heap, Atlas và 6 URL/tỷ trọng bài cũ, restart backend 5003 lần lượt với cache tắt và bật. Đo 10/50 VUs trong 60 giây, 200 VUs trong 120 giây; warmup riêng 15 giây mỗi biến thể. Đo thêm một ID chi tiết sản phẩm ở 5 RPS trong 60 giây mỗi biến thể; phần này tạo khoảng 600 sự kiện `product_view` thật nếu tất cả request thành công. Không xóa lượt xem hoặc gọi checkout/provider.

Chạy riêng một bài, chấp nhận gián đoạn ngắn khi restart API/Socket.IO. Runner xác minh đúng process/artifact từ `work/live-server-process.json`, dùng launcher bật/tắt cache rõ ràng và bật lại cache trong `finally` sau lỗi thông thường. Không đổi config hoặc deploy artifact khác trong khi đo. Không dừng cưỡng bức runner nếu muốn bước khôi phục được chạy.

Kết quả giữ trong `work/cache-load-comparison/<UTC timestamp>/`: log/summary k6, snapshot bộ đếm Mongo/cache, mẫu tài nguyên, JSON tổng hợp và CSV. Counter riêng tính request hoàn tất trong cửa sổ tải; latency/error vẫn gồm phần drain. Không xuất NDJSON tất cả metric, tránh overhead nhiều GB khi cache tăng throughput. Reporter lưu bản Markdown vào `reports/catalog-redis-2026-12-07.md`.

Đây là phép đo các key được đọc lặp lại. Không đại diện cho mọi request là key lạnh, dữ liệu bị cập nhật liên tục, Redis outage hay trần công suất production. So sánh với báo cáo cũ là tham khảo; kết luận chính dựa trên A/B cùng artifact trong lượt mới.

## Tăng tải khi Redis đang bật

Kết quả đã chạy: [400, 800 và 1.000 luồng ngày 07/12/2026](reports/catalog-redis-high-concurrency-2026-12-07.md). Mỗi mức 120 giây, có ghi lỗi kết nối và giới hạn máy phát tải. Chỉ cache bật ở ba mức này; đối chiếu cache tắt/bật nằm ở bài 10/50/200 VUs phía trên.

```powershell
node load-tests/catalog/compare-cache.cjs --cached-only --concurrency=400,800,1000 --duration=120
node load-tests/catalog/report-cache-high-concurrency.cjs
```

Giữ JVM hiện tại và cache bật, không restart giữa các mức. Chỉ dùng 6 nhóm catalog của bài trước, không chạy kịch bản chi tiết sản phẩm. Các mức dùng constant VUs, gửi tiếp ngay sau response, không đặt RPS mục tiêu. Log/summary/tài nguyên và kiểm tra frontend/monitoring sau tải nằm trong `work/cache-load-high-concurrency/<UTC timestamp>/`. Reporter đối chiếu mức 200 VUs từ bài A/B trước và ghi riêng lỗi kết nối, không coi chúng là request thành công. Cần chạy đúng fixture/artifact trước để so sánh.

## Bài đo catalog gốc

Kết quả đã chạy: [báo cáo tổng hợp ngày 06/12/2026](reports/catalog-2026-12-06.md), gồm các lượt trước/sau tạm dừng và xác nhận giữ tải. Không lấy mức đạt ở một bước ngắn làm cam kết tải duy trì.

Chạy trên backend Java **5003** hiện tại và database Atlas đang cấu hình. Đây là bài đo đầu tiên cho catalog đọc dữ liệu, không phải khả năng phục vụ toàn bộ ứng dụng hoặc số người dùng đồng thời.

## Chạy

Từ thư mục `miroir-java`, trên Windows:

```powershell
./load-tests/install-k6.ps1
node load-tests/catalog/run.cjs --smoke
node load-tests/catalog/run.cjs
node load-tests/catalog/enrich-report.cjs
```

Installer ghim k6 2.4.0, kiểm tra SHA-256 từ release chính thức và giải nén vào `.tools`, không cài global. Runner mặc định chỉ cho phép localhost 5003 và chỉ gửi GET tới allowlist catalog; không đọc khóa MongoDB/provider. Chạy một bài tại một thời điểm.

Mặc định tăng các mức **1, 2, 5, 10, 15, 20, 30, 40, 60, 80, 100 RPS**, mỗi mức 60 giây; warmup 15 giây không dùng để kết luận. Sau hai mức liên tiếp không đạt SLO thì dừng tăng. Mức đạt cao nhất được chạy xác nhận thêm 120 giây sau thời gian nghỉ 15 giây.

Có thể chọn mức và thời gian khác, tối đa 100 RPS / 600 giây mỗi mức:

```powershell
node load-tests/catalog/run.cjs --rates=1,2,5,10,15,20 --duration=60 --confirm=120 --p95-ms=1000
```

## Tìm điểm bão hòa, không giới hạn RPS

```powershell
node load-tests/catalog/run.cjs --mode=breakpoint --duration=60 --confirm=120
node load-tests/catalog/enrich-report.cjs
```

Profile `breakpoint` dùng constant VUs: mỗi luồng gửi request tiếp theo ngay sau khi request trước hoàn tất, không sleep và không đặt RPS mục tiêu. Tăng 5 → 10 → 25 → 50 → 100 → 200 → 400 → 800 luồng rồi tiếp tục nhân đôi nếu throughput còn tăng. Đây là số luồng HTTP đang hoạt động, không phải số người dùng thực tế.

Profile này **không dừng theo p95, tỷ lệ lỗi, RAM trống hoặc health**. Các chỉ số vẫn được ghi lại. Timeout mỗi HTTP request là 60 giây; mỗi mức giữ tải 60 giây, sau đó cho request đang chạy tối đa 65 giây để kết thúc. Những thời gian này không phải giới hạn RPS.

Bài kết thúc khi ba lần tăng số luồng liên tiếp đều tăng không quá 10% so với throughput thành công tốt nhất đã đo, hoặc tiến trình không thể tiếp tục. Đây là tiêu chí xác nhận bão hòa, không khẳng định server phải crash mới đạt giới hạn. Nếu k6 hết tài nguyên hoặc lỗi thì ghi là giới hạn máy phát tải; không coi đó là giới hạn backend. Mức tốt nhất đủ điều kiện được xác nhận thêm 120 giây. Tách riêng throughput tổng và throughput trả đúng HTTP/contract; phản hồi lỗi không được tính là năng lực phục vụ thành công.

`--concurrency=5,10,25,50` cho phép chọn danh sách mức thử cụ thể; khi dùng tùy chọn này bài sẽ kết thúc ở mức cuối nếu chưa gặp bão hòa. `--smoke` là lượt ngắn kiểm tra công cụ, không dùng để công bố công suất.

Các giới hạn và SLO bên dưới áp dụng cho chế độ mặc định, không áp dụng cho `breakpoint`.

## Workload và điều kiện đạt

| Case | Tỷ trọng | Request |
| --- | ---: | --- |
| browse | 40% | Danh sách trang 1, limit 12 |
| search | 20% | Tìm theo danh mục từ dữ liệu thực tế |
| filter | 15% | Lọc danh mục và khoảng giá |
| page2 | 10% | Danh sách trang 2, limit 12 |
| shop | 10% | Trang shop đang xuất hiện trong catalog |
| outfits | 5% | Danh sách outfit, limit 12 |

Một iteration có đúng **một request**, dùng constant-arrival-rate để tải không tự giảm khi server chậm. Các case được rải đều theo chuỗi xác định, không phụ thuộc tốc độ response. Preflight gọi từng case trước khi đo, kiểm tra HTTP và cấu trúc `success/code/result`. Mọi request trong bài cũng được kiểm tra contract; HTTP 200 nhưng sai payload vẫn tính lỗi.

Mốc mặc định, được đặt trước khi tăng tải:

- p95 **tổng workload** dưới 1.000 ms; đây chưa phải yêu cầu riêng cho mọi endpoint.
- Tỷ lệ lỗi HTTP/contract dưới 1%.
- Không có dropped iterations.
- RPS hoàn tất trong cửa sổ đo đạt ít nhất 95% RPS mục tiêu.
- Chạy hết thời gian của mức đó và k6 không vi phạm threshold.

Runner dừng tăng sớm khi latency p95 lên 5 giây, lỗi lên 5%, không gửi đủ tải, hoặc bài bị cắt ngắn. Watchdog dừng k6 khi backend health thất bại hai lần liên tiếp hoặc máy còn dưới 1 GB RAM trống. Chỉ process k6 do runner tạo được dừng; không dừng Java. Endpoint health là phép đo availability nhẹ, không thay thế SLO nghiệp vụ.

Cần ít nhất 1.250 MB RAM khả dụng trước khi bắt đầu để chừa khoảng trống cho k6 và bộ lấy mẫu. Warmup bị ngắt hoặc vi phạm guard thì không tiếp tục tăng tải. Báo cáo ghi riêng stop cause, request chưa hoàn tất và dropped; zero lỗi trong request đã xong không có nghĩa mọi request gửi vào đều được phục vụ.

Không gọi API chi tiết sản phẩm vì endpoint đó ghi `product_view`; không tạo lượt xem giả hàng loạt. Không gọi feedback, checkout, thanh toán, email hoặc AI. Vẫn đọc Atlas thật, nên kết quả gồm độ trễ mạng và giới hạn tài nguyên/gói Atlas.

## Kết quả

Mỗi lần chạy tạo thư mục riêng trong `work/k6-catalog/<UTC timestamp>/`; `latest.json` trỏ tới lần có báo cáo mới nhất. Timestamp file là UTC, Grafana hiển thị theo timezone trình duyệt.

- `REPORT.md`: bảng từng mức, kết luận phạm vi, link Grafana đúng thời gian và thống kê từng case sau khi chạy enrich.
- `report.json`, `results.csv`: mục tiêu, RPS thực tế/thành công, p50/p95/p99/max, lỗi, dropped và xác nhận giữ tải.
- `per-case.csv`: số mẫu/lỗi/p95/p99 của từng case; không nên diễn giải p95 khi chỉ có vài mẫu.
- `resources.csv`: Java CPU/heap, Mongo p95/ops/pool và CPU/RAM của máy phát tải.
- Mỗi phase có `k6.log`, `summary.json`, `requests.ndjson`, `resources.json`, `prometheus.json`.
- `fixture.json`: các URL cố định và tỷ trọng dùng trong bài. Không lưu response document hoặc thông tin đăng nhập trong raw metric logs.

**RPS thực tế** tính từ số request hoàn tất trong đúng cửa sổ tạo tải. Request hoàn tất sau cửa sổ không làm tăng RPS đó nhưng vẫn nằm trong latency/error statistics. `dropped_iterations` có nghĩa lượt gửi chưa khởi chạy; không được coi chúng là request thành công. Các test tính toán được chạy bằng:

```powershell
node --test load-tests/catalog/results.test.cjs
```

Một mức đạt trong 60 giây chỉ là **mức đã đo đạt SLO của workload này**. Chạy xác nhận 120 giây tăng độ tin cậy nhưng không thay thế soak test nhiều giờ. Nếu tất cả mức đều đạt, chỉ kết luận đã đạt đến mức lớn nhất đã thử, không kết luận đó là giới hạn tuyệt đối. Nếu confirmation thất bại, chưa có mức chịu tải duy trì được xác nhận và cần thử giữ tải ở mức thấp hơn.

k6 native và Java chạy chung máy Windows; kết quả không đại diện cho máy production khác. Kiểm tra generator CPU, RAM và dropped trước khi kết luận backend bão hòa. CPU/RAM máy chủ Atlas không nằm trong bộ số liệu client hiện tại. Không đổi heap, index, cache hoặc code nghiệp vụ giữa các mức để tránh làm thay đổi đối tượng đo.

## Nguồn

- [k6 constant-arrival-rate](https://grafana.com/docs/k6/latest/using-k6/scenarios/executors/constant-arrival-rate/)
- [k6 thresholds](https://grafana.com/docs/k6/latest/using-k6/thresholds/)
- [k6 metrics và dropped iterations](https://grafana.com/docs/k6/latest/using-k6/metrics/reference/)
