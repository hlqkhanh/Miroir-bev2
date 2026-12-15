# Catalog Redis — 400, 800 và 1.000 luồng — 2026-12-07

Đã chạy tuần tự 400 → 800 → 1.000 VUs, mỗi mức giữ 120 giây. Throughput thành công cao nhất trong ba mức này là 2904.86 RPS tại 1000 VUs, p95 353.51 ms. Không coi mức cao nhất đã thử là trần tuyệt đối.

## Điều kiện đo

Giữ nguyên JVM hiện có, không restart/deploy lại giữa các mức; cache Redis luôn bật. Artifact SHA-256 `EC971D49E1AC886927374479D89B3796B4428A75714A8ADA81D77AF6DDF14533`, API 5003, Socket.IO 5004, frontend 5175, MongoDB Atlas thật, Java heap tối đa 512 MB. k6 k6.exe v2.4.0 (commit/dd9395906d, go1.26.11, windows/amd64), Windows 12 logical CPU và 15.8 GB RAM. Warmup 15 giây không dùng để kết luận.

Giữ đúng URL/tỷ trọng bài trước: browse 40%, search 20%, filter 15%, page2 10%, shop 10%, outfits 5%. Một VU gửi request tiếp theo ngay khi request trước xong, không sleep, không đặt RPS mục tiêu. Đây là luồng HTTP hoạt động liên tục, không phải số người dùng thực hay một đợt request chỉ gửi một lần.

Không dừng theo p95/lỗi/health/RAM; vẫn ghi các chỉ số. HTTP timeout 60 giây, drain tối đa 65 giây. Chỉ gửi GET catalog trong allowlist, không gọi chi tiết sản phẩm, checkout, thanh toán/AI hoặc sửa dữ liệu. Nếu công cụ phát tải lỗi thì ghi là giới hạn công cụ/máy, không tự kết luận backend đã đạt trần.

## Kết quả

| Luồng | Giây | RPS thành công trong cửa sổ | p50 ms | p95 ms | p99 ms | Request lỗi | Lỗi % | Chưa hoàn tất | Dropped | p95 < 1 giây và lỗi < 1% |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 200 (lượt trước) | 120 | 2840.87 | 32.86 | 127.93 | 245.36 | 0 | 0.0000 | 0 | 0 | Đạt |
| 400 | 120 | 2886.49 | 49.34 | 203.53 | 359.32 | 35 | 0.0101 | 0 | 0 | Đạt |
| 800 | 120 | 2496.34 | 104.66 | 380.23 | 568.95 | 307 | 0.1021 | 0 | 0 | Đạt |
| 1000 | 120 | 2904.86 | 106.33 | 353.51 | 572.47 | 512 | 0.1463 | 0 | 0 | Đạt |

Ba phase hoàn tất tổng cộng 997338 request (gồm cả drain), trong đó 854 request lỗi. Mức 1.000 VUs có throughput cao hơn mức 200 VUs tham chiếu khoảng 2.25%, dù số luồng tăng 5 lần; đã có dấu hiệu throughput đi ngang trong cấu hình chung máy này. Không dùng mức 800 thấp hơn để khẳng định quy luật giảm đơn điệu, vì tài nguyên và traffic ngoài bài đo biến động.

RPS thành công chỉ tính request trả HTTP 200 và đúng contract trong 120 giây tạo tải. p95/p99/lỗi tính cả request hoàn tất trong phần drain. Chưa hoàn tất = started − completed; dropped là lượt chưa khởi chạy. Mốc p95 < 1 giây, lỗi < 1%, zero dropped/unfinished được dùng để phân loại kết quả, không dùng làm điều kiện dừng.

Mức 200 VUs lấy từ lượt A/B trước, cùng artifact, URL, tỷ trọng và thời gian 120 giây. Khác thời điểm nên tài nguyên máy và traffic bên ngoài có thể khác; xem dữ liệu gốc của cả hai lượt.

Lượt này chỉ đo khi cache bật. Cache tắt đã được đo ở 10, 50 và 200 VUs trong báo cáo A/B trước; chưa có phép đo cùng artifact với cache tắt ở 400, 800 và 1.000 VUs. Không coi các bài lịch sử khác artifact/thời điểm là A/B trực tiếp tại các mức đó.

## Phân loại lỗi

| Luồng | Request lỗi theo summary | Warning Request Failed | Connection refused | Timeout | Warning khác |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 400 | 35 | 35 | 35 | 0 | 0 |
| 800 | 307 | 307 | 307 | 0 | 0 |
| 1000 | 512 | 512 | 512 | 0 | 0 |

Không loại lỗi kết nối khỏi tỷ lệ lỗi. Connection refused nghĩa là TCP connection không được chấp nhận tại thời điểm đó, không phải một response HTTP 500. Không đủ số liệu socket/accept backlog để khẳng định nguyên nhân chính xác; PID giữ nguyên và health sau tải thành công không có nghĩa mọi request trong tải đều thành công. Nếu warning và số lỗi summary không khớp, phần chênh lệch chưa được phân loại, không tự quy cho lỗi DB.

Thời gian warning đầu/cuối (UTC+07, độ phân giải một giây): 400 VUs: 2026-12-07T22:54:18+07:00 → 2026-12-07T22:54:18+07:00; 800 VUs: 2026-12-07T22:56:19+07:00 → 2026-12-07T22:56:20+07:00; 1000 VUs: 2026-12-07T22:58:20+07:00 → 2026-12-07T22:58:21+07:00. Các warning trong lượt này tập trung ở đầu mỗi phase, khi các VU đồng loạt mở kết nối; vẫn giữ toàn bộ lỗi trong bảng.

## MongoDB và cache

| Luồng | Mongo command | Command / request k6 thành công | Cache hit | Miss | Coalesced | Redis error |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400 | 180 | 0.00052 | 39252 | 24 | 307502 | 0 |
| 800 | 524 | 0.00174 | 27189 | 31 | 273184 | 0 |
| 1000 | 154 | 0.00044 | 31877 | 19 | 317458 | 0 |

Bộ đếm Mongo/cache là toàn instance, gồm cả drain và traffic ngoài bài đo; mẫu số command/request là request k6 thành công, không phải số chính xác dành riêng cho k6. Coalesced là dùng chung future trong JVM, không đồng nghĩa một lần Redis hit. Các phase dài hơn TTL 30–33 giây, bao gồm hết hạn và tải lại. Không có distributed lock.

Traffic ngoài workload chính quan sát được: 800 VUs: 14 detail hit, 20 insert command shop_events.

## Tài nguyên và giới hạn

| Luồng | CPU k6 % toàn máy | CPU Java % toàn máy | RAM trống thấp nhất MB | Heap Java max MB | Mongo pool in-use max | Mongo chờ max | Mẫu metrics thiếu |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400 | 37.13 | 40.30 | 394 | 274.3 | 3 | 0 | 0 |
| 800 | 35.00 | 35.84 | 300 | 297.4 | 2 | 0 | 0 |
| 1000 | 39.61 | 40.22 | 871 | 323.4 | 1 | 0 | 0 |

CPU được ước lượng từ chênh lệch CPU time giữa mẫu đầu/cuối, chia số logical CPU. k6 và Java chạy chung máy, nên khi tăng VUs máy phát tải, JVM, Redis/Docker và các ứng dụng khác cạnh tranh CPU/RAM. RAM/heap/pool là mẫu định kỳ, không bảo đảm bắt được mọi đỉnh. Thiếu mẫu metrics không tự chứng minh API sập. Chưa đo CPU/RAM server Atlas.

Nếu throughput không tăng tương ứng hoặc p95 tăng khi thêm VUs, chỉ kết luận có dấu hiệu bão hòa trong cấu hình đo chung máy này; cần máy phát tải riêng để tách giới hạn client khỏi backend. Không quy đổi RPS thành số người dùng và không cam kết production có cùng công suất.

## p95/p99 theo case

| Luồng | Case | p95 ms | p99 ms |
| ---: | --- | ---: | ---: |
| 400 | outfits | 179.23 | 318.17 |
| 400 | search | 211.57 | 384.49 |
| 400 | filter | 211.32 | 370.09 |
| 400 | browse | 206.82 | 364.75 |
| 400 | shop | 168.76 | 297.06 |
| 400 | page2 | 204.72 | 356.79 |
| 800 | browse | 386.55 | 588.29 |
| 800 | shop | 356.95 | 523.37 |
| 800 | search | 380.33 | 581.31 |
| 800 | page2 | 376.93 | 545.97 |
| 800 | filter | 382.54 | 574.63 |
| 800 | outfits | 360.09 | 522.39 |
| 1000 | page2 | 355.42 | 588.90 |
| 1000 | filter | 363.33 | 582.96 |
| 1000 | shop | 317.23 | 523.66 |
| 1000 | search | 356.07 | 577.39 |
| 1000 | outfits | 320.32 | 529.09 |
| 1000 | browse | 360.52 | 577.26 |

## Sau tải và dữ liệu gốc

9 kiểm tra frontend và 10 kiểm tra monitoring/security đều đạt; không có JavaScript runtime error hoặc HTTP 5xx trong bài UI sau tải. Backend giữ cache bật, frontend/Socket.IO vẫn hoạt động. Không thay đổi code nghiệp vụ, heap, index hay cấu hình cache để cải thiện số đo.

[API Grafana](http://localhost:3000/d/miroir-api?from=1796658858571&to=1796659221082) · [MongoDB Grafana](http://localhost:3000/d/miroir-mongodb-client?from=1796658858571&to=1796659221082).

Dữ liệu gốc: `D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir-java\work\cache-load-high-concurrency\2026-12-07T15-54-01-262Z`. Mỗi phase có k6.log, summary.json, resources.json; toàn lượt có JSON/CSV, fixture URL, kiểm tra payload và kết quả frontend/monitoring. Dữ liệu tham chiếu 200 VUs: `D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir-java\work\cache-load-comparison\2026-12-07T15-33-27-797Z`.

## Chạy lại

```powershell
node load-tests/catalog/compare-cache.cjs --cached-only --concurrency=400,800,1000 --duration=120
node load-tests/catalog/report-cache-high-concurrency.cjs
```

Bài này không gọi API chi tiết để không tạo thêm lượt xem hàng loạt. Các key cố định được đọc lặp lại là tình huống thuận lợi cho cache; kết quả không áp dụng nguyên xi cho mọi request là key lạnh, nhiều ghi gây invalidation, Redis outage hoặc các luồng mua hàng.
