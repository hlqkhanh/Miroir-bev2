# So sánh tải catalog trước/sau Redis — 2026-12-07

## Thiết kế phép đo

Đo A/B trên cùng artifact SHA-256 `EC971D49E1AC886927374479D89B3796B4428A75714A8ADA81D77AF6DDF14533`, API 5003, Atlas thật, Java 21, heap tối đa 512 MB. Cache tắt rồi bật; restart trước mỗi biến thể và warmup 15 giây (không đưa vào bảng). k6.exe v2.4.0 (commit/dd9395906d, go1.26.11, windows/amd64); cùng máy Windows 12 logical CPU, 15.8 GB RAM. Không thay đổi code nghiệp vụ, index hay heap giữa hai biến thể; runner không sửa dữ liệu sản phẩm. Riêng lượt xem vẫn được ghi, và traffic ngoài bài đo không bị chặn. Có gián đoạn ngắn khi restart và Socket.IO kết nối lại.

Workload chính giữ đúng 6 URL và tỷ trọng bài cũ: browse 40%, search 20%, filter 15%, page2 10%, shop 10%, outfits 5%. Mỗi VU gửi request tiếp theo sau khi request trước hoàn tất, không sleep và không giới hạn RPS. 10 và 50 VUs giữ 60 giây, 200 VUs giữ 120 giây. Đây là các key cố định được lặp lại, không phải mỗi request một query/ID khác nhau.

Chi tiết sản phẩm được đo riêng ở 5 request/giây trong 60 giây cho mỗi biến thể, cùng một ID. Bài đo tạo 602 lượt xem thành công trong analytics thật; không xóa hoặc bỏ qua việc ghi lượt xem. Không gọi checkout, thanh toán, AI hay sửa giá/tồn kho.

Mẫu payload lấy lại sau khi kết thúc các phase, xác nhận các danh sách không phải response rỗng. Đây không phải kích thước đo trên từng request và có thể khác nếu dữ liệu được writer khác cập nhật.

| Case | Phần tử trả về | Kích thước JSON (byte) |
| --- | ---: | ---: |
| browse | 12 | 41714 |
| search | 12 | 33416 |
| filter | 12 | 33416 |
| page2 | 12 | 31085 |
| shop | 1 | 524 |
| outfits | 2 | 512 |

## Kết quả A/B trên cùng bản JAR

| Tải | Giây | RPS thành công cache tắt | Cache bật | Tăng throughput | p95 tắt (ms) | p95 bật (ms) | Giảm p95 | Lỗi tắt / bật |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 10 VUs | 60 | 18.30 | 1840.95 | 100.60× | 818.31 | 7.64 | 99.07% | 0.00% / 0.00% |
| 50 VUs | 60 | 20.78 | 2053.52 | 98.81× | 3034.10 | 43.03 | 98.58% | 0.00% / 0.00% |
| 200 VUs | 120 | 25.08 | 2840.87 | 113.26× | 10021.80 | 127.93 | 98.72% | 0.00% / 0.00% |
| 5 RPS detail | 60 | 4.98 | 5.00 | 1.00× | 350.19 | 65.28 | 81.36% | 0.00% / 0.00% |

RPS chỉ tính request hoàn tất và đúng contract trong cửa sổ tạo tải. Request hoàn tất sau cửa sổ vẫn nằm trong p95 và tỷ lệ lỗi. Timeout request 60 giây, drain tối đa 65 giây. Tất cả mức trong bảng phải ghi rõ dropped và unfinished ở JSON; báo cáo này được tạo sau khi xác nhận cả hai đều bằng 0.

## Tác động đến MongoDB và cache

| Tải | Mongo command toàn instance / request k6 thành công (tắt) | Bật | Giảm | Product find tắt / bật | Cache hit / miss / coalesced toàn instance (bật) |
| --- | ---: | ---: | ---: | ---: | ---: |
| 10 VUs | 5.6616 | 0.0007 | 99.99% | 56 / 3 | 60194 / 12 / 50261 |
| 50 VUs | 5.7779 | 0.0046 | 99.92% | 73 / 35 | 27008 / 22 / 96302 |
| 200 VUs | 5.6660 | 0.0006 | 99.99% | 165 / 10 | 46141 / 23 / 294948 |
| 5 RPS detail | 6.0864 | 1.1362 | 81.33% | 303 / 5 | 295 / 3 / 3 |

Mongo command là chênh lệch bộ đếm driver trước/sau từng phase, gồm cả drain; không đồng nghĩa một repository call. Bộ đếm là của toàn instance, còn mẫu số là request k6 thành công, nên tỷ lệ này là số quan sát chuẩn hóa và có thể gồm command từ traffic khác. Cache hit chi tiết vẫn ghi Mongo analytics insert, vì vậy tổng Mongo command không bằng 0. Cache lookup hit và coalesced được tách riêng; không gọi tất cả coalesced là Redis hit. TTL 30 giây + jitter tối đa 10% nên các lượt 60/120 giây bao gồm lần hết hạn và tải lại.

Đã phát hiện traffic ngoài workload chính (workload chính không gọi API chi tiết): cache-on/vus-50: 16 detail cache hit, 24 insert command vào shop_events; cache-on/vus-200: 1 detail cache hit, 2 insert command vào shop_events. Không quy tất cả bộ đếm Mongo/cache này cho riêng k6. Chỉ số latency, throughput và lỗi của k6 vẫn lấy từ chính các request do k6 gửi.

Đối chiếu phase chi tiết: mỗi request thành công vẫn tương ứng một insert command analytics trong lượt đo này. Số find bao gồm mọi lệnh find products của instance trong phase; một loader có thể đọc products nhiều lần nên không đồng nghĩa số cache miss.

| Cache | Request chi tiết thành công | Insert command shop_events | Product find |
| --- | ---: | ---: | ---: |
| cache-off | 301 | 301 | 303 |
| cache-on | 301 | 301 | 5 |

## p95 từng nhóm request

| Tải | Case | p95 cache tắt (ms) | Cache bật (ms) |
| --- | --- | ---: | ---: |
| vus-10 | shop | 591.48 | 6.28 |
| vus-10 | page2 | 782.99 | 7.71 |
| vus-10 | browse | 829.43 | 7.93 |
| vus-10 | search | 797.91 | 7.72 |
| vus-10 | filter | 808.80 | 7.57 |
| vus-10 | outfits | 735.82 | 6.33 |
| vus-50 | shop | 1945.57 | 35.83 |
| vus-50 | browse | 3058.17 | 44.44 |
| vus-50 | outfits | 2996.98 | 36.97 |
| vus-50 | page2 | 3067.41 | 41.38 |
| vus-50 | filter | 3010.75 | 44.22 |
| vus-50 | search | 3020.40 | 43.35 |
| vus-200 | outfits | 8979.22 | 104.11 |
| vus-200 | browse | 10056.58 | 133.70 |
| vus-200 | page2 | 9997.78 | 129.16 |
| vus-200 | search | 10051.47 | 127.60 |
| vus-200 | filter | 10024.38 | 134.33 |
| vus-200 | shop | 5707.64 | 97.58 |
| detail-5rps | hot-detail | 350.19 | 65.28 |

## Đối chiếu bài đo cũ ngày 06/12

| Luồng | Giây bài cũ | RPS thành công cũ | p95 cũ (ms) | RPS cache mới | p95 cache mới (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| 10 | 60 | 18.53 | 821.65 | 1840.95 | 7.64 |
| 50 | 60 | 21.87 | 3016.41 | 2053.52 | 43.03 |
| 200 | 120 | 25.71 | 9926.58 | 2840.87 | 127.93 |

Bảng lịch sử để tham khảo: URL/tỷ trọng giống nhau nhưng khác artifact và thời điểm, dữ liệu/điều kiện mạng Atlas cũng có thể khác. Kết luận hiệu quả cache ưu tiên bảng A/B cùng JAR hôm nay. Số RPS lịch sử ở đây dùng successfulRps trong toàn cửa sổ, không dùng steady RPS 30 giây cuối để tránh trộn hai cách tính.

## Tài nguyên và giới hạn

| Cache | Tải | RAM trống nhỏ nhất (MB) | CPU k6 (% toàn máy, ước lượng) | CPU Java (% toàn máy, ước lượng) |
| --- | --- | ---: | ---: | ---: |
| cache-off | vus-10 | 1741 | 0.35 | 2.74 |
| cache-off | vus-50 | 834 | 0.25 | 2.18 |
| cache-off | vus-200 | 926 | 0.42 | 1.84 |
| cache-off | detail-5rps | 1347 | 0.13 | 0.48 |
| cache-on | vus-10 | 1180 | 22.60 | 29.37 |
| cache-on | vus-50 | 830 | 26.37 | 31.63 |
| cache-on | vus-200 | 683 | 36.10 | 40.05 |
| cache-on | detail-5rps | 783 | 0.10 | 0.25 |

CPU ước lượng từ chênh lệch CPU time giữa các lần lấy mẫu, chia số logical CPU; k6 và Java cùng máy nên máy phát tải có thể cạnh tranh tài nguyên với backend. RAM là mẫu định kỳ, không phải giá trị nhỏ nhất liên tục. Không có CPU/RAM máy chủ Atlas để kết luận chi tiết bottleneck DB.

Kết quả chủ yếu chứng minh lợi ích của cache với các key được đọc lặp lại. Không suy ra cùng thông lượng khi mọi request là key lạnh, khi có nhiều ghi làm tăng generation, hoặc khi Redis lỗi. Không quy đổi thành số người dùng; chưa tìm trần tuyệt đối hay chạy soak test nhiều giờ. Request chi tiết vẫn phụ thuộc tốc độ ghi lượt xem MongoDB. Khi chạy, các app khác trên máy và traffic ngoài bài đo không bị khóa, có thể ảnh hưởng kết quả.

Runtime cuối bài: cache bật tại API 5003, Socket.IO 5004, frontend 5175. Health đã xác nhận. Sau tải, 9 kiểm tra frontend trên Atlas thật và 10 kiểm tra monitoring/security đều đạt; không có JavaScript runtime error hoặc HTTP 5xx trong bài UI. [API Grafana](http://localhost:3000/d/miroir-api?from=1796657638121&to=1796658276844) · [MongoDB Grafana](http://localhost:3000/d/miroir-mongodb-client?from=1796657638121&to=1796658276844).

Dữ liệu gốc: `D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir-java\work\cache-load-comparison\2026-12-07T15-33-27-797Z`. Mỗi phase giữ k6.log, summary.json và resources.json (metrics trước/sau và mẫu host). Không xuất NDJSON mọi metric để tránh overhead/file nhiều GB khi cache tăng RPS. Các Counter trong k6 ghi riêng completion trong cửa sổ đo. JSON tổng hợp và CSV được lưu cùng thư mục.

## Chạy lại

```powershell
node load-tests/catalog/compare-cache.cjs
node load-tests/catalog/report-cache-comparison.cjs
```

Runner chỉ thao tác backend localhost 5003 đúng artifact và metadata hiện tại; cache được bật lại trong finally nếu bài dừng/lỗi thông thường. Không chạy song song với bài tải khác. Dừng cưỡng bức cả tiến trình Node hoặc tắt máy không bảo đảm finally chạy; khi đó kiểm tra runtime và bật lại bằng `./tools/start-live-check.ps1 -EnableCatalogCache` sau khi dừng đúng API instance.
