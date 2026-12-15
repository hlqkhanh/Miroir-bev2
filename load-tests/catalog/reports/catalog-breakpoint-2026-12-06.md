# Miroir — đo điểm bão hòa catalog ngày 06/12/2026

Backend Java cổng 5003, PID 10200, Atlas thật. Artifact SHA-256: `4BD6979E048B5056E280F6FBCE598A84867A37BDB2E49E65BA7E7DF75746CBDB`. Không thay heap, index, cache hoặc code backend giữa các mức.

**Không giới hạn RPS; không dừng theo ngưỡng p95, lỗi, RAM trống hoặc health.** k6 dùng constant VUs, mỗi luồng gửi tiếp ngay khi request trước hoàn tất. Tăng 5 → 10 → 25 → 50 → 100 → 200 → 400 → 800; nếu chưa bão hòa thì tiếp tục nhân đôi. HTTP timeout 60 giây, giữ tải mỗi mức 60 giây, drain tối đa 65 giây. Lượt xác nhận giữ tải 120 giây.

Dừng tăng tải vì: 3 increasing load steps added no more than 10% useful steady throughput: observed saturation. Ba mức tăng liên tiếp không cải thiện quá 10% throughput thành công. Không phải dừng vì vượt giới hạn độ trễ hoặc tỷ lệ lỗi.

| Luồng | Thời gian tạo tải | RPS thành công toàn lượt | RPS thành công 30 giây cuối | p95 | p99 | Lỗi |
|---:|---:|---:|---:|---:|---:|---:|
| 5 | 60s | 15.77 | 15.80 | 0.45s | 0.55s | 0.00% |
| 10 | 60s | 18.53 | 18.53 | 0.82s | 0.85s | 0.00% |
| 25 | 60s | 19.93 | 19.87 | 1.85s | 1.94s | 0.00% |
| 50 | 60s | 21.87 | 22.07 | 3.02s | 3.07s | 0.00% |
| 100 | 60s | 25.78 | 26.30 | 5.01s | 5.93s | 0.00% |
| 200 | 60s | 25.30 | 26.60 | 9.13s | 10.07s | 0.00% |
| 400 | 60s | 25.28 | 26.67 | 17.03s | 18.01s | 0.00% |
| 800 | 60s | 25.25 | 26.77 | 32.09s | 33.10s | 7.88% |
| 400 (xác nhận) | 120s | 25.73 | 26.60 | 17.04s | 18.00s | 4.10% |
| 200 (xác nhận) | 120s | 25.71 | 26.23 | 9.93s | 10.30s | 0.00% |

Lượt xác nhận 200 luồng: 25.71 RPS thành công tính cả cửa sổ tạo tải, 26.23 RPS trong 30 giây cuối; chạy đủ: true; request chưa hoàn tất: 0.

Ở mức 800, log ghi 198 lỗi kết nối bị từ chối (connection refused), không có request timeout. Java PID giữ nguyên. Throughput lỗi không tính vào RPS thành công. Số luồng HTTP không tương đương số người dùng.

| Mức | Java CPU cao nhất | Heap cao nhất | Mongo pool đang dùng cao nhất | Đợi pool cao nhất | k6 CPU / toàn máy | k6 RAM cao nhất |
|---|---:|---:|---:|---:|---:|---:|
| vus-5 | 5.47% | 35.77% | 12 | 0 | 0.37% | 34.91 MB |
| vus-10 | 1.30% | 17.00% | 10 | 0 | 0.39% | 37.93 MB |
| vus-25 | 0.92% | 16.29% | 25 | 0 | 0.37% | 45.38 MB |
| vus-50 | 0.95% | 16.77% | 50 | 0 | 0.37% | 56.30 MB |
| vus-100 | 1.21% | 38.59% | 100 | 10 | 0.28% | 77.73 MB |
| vus-200 | 1.55% | 38.88% | 100 | 99 | 0.63% | 117.19 MB |
| vus-400 | 1.41% | 51.13% | 100 | 99 | 0.45% | 205.27 MB |
| vus-800 | 1.45% | 36.39% | 1 | 0 | 0.53% | 351.16 MB |
| confirmation | 1.59% | 53.17% | 100 | 99 | 0.41% | 208.88 MB |
| confirmation-load-200 | 1.55% | 53.82% | 100 | 99 | 0.45% | 121.88 MB |

**Thiếu metrics ở vus-800:** 4 mẫu scrape thất bại, chỉ có 1 mẫu pool. Các số Java/pool của mức này không phản ánh đỉnh thực tế; đặc biệt không diễn giải pool = 1 là hết tắc nghẽn. Số RPS/lỗi lấy trực tiếp từ k6 vẫn được giữ đầy đủ.

Pool MongoDB chạm 100 kết nối và có hàng đợi ở tải cao. Đây là bằng chứng tắc nghẽn tại đường truy cập database/pool; chưa xác định truy vấn nào hay quota Atlas nào là nguyên nhân gốc. Metrics Mongo bao gồm thời gian driver và mạng, không phải CPU/RAM máy chủ Atlas. CPU k6 và Java được đối chiếu để tránh nhầm giới hạn máy phát tải thành giới hạn backend.

Kết quả chỉ áp dụng cho một instance hiện tại với hỗn hợp GET: browse 40%, search 20%, filter 15%, trang 2 10%, shop 10%, outfits 5%. Không bao gồm checkout, đăng nhập, Socket.IO, AI, ghi database hay tải ảnh. Không phải giới hạn tuyệt đối của Spring Boot hoặc mức nên chạy production. Mức bão hòa có độ trễ cao; cần chọn ngân sách độ trễ riêng khi đặt công suất vận hành.

Số RPS chỉ đếm response hoàn tất trong cửa sổ tạo tải. Response hoàn tất khi drain chỉ góp vào latency và tỷ lệ lỗi. Steady RPS lấy 30 giây cuối, cần đọc cùng RPS toàn lượt; không thay thế soak test dài. k6 và Java chạy cùng máy Windows, gồm cả độ trễ mạng đến Atlas. Traffic trình duyệt đang mở có thể cùng dùng tài nguyên backend.

[Grafana API/JVM](http://localhost:3000/d/miroir-api?from=1796532080315&to=1796532911163) · [Grafana MongoDB](http://localhost:3000/d/miroir-mongodb-client?from=1796532080315&to=1796532911163)

Dữ liệu gốc: [REPORT.md](D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir-java/work/k6-catalog/2026-12-06T04-41-17-850Z/REPORT.md), [CSV](D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir-java/work/k6-catalog/2026-12-06T04-41-17-850Z/results.csv), [JSON](D:/FPT_PROCESS/semeters/S7_SU26/EXE101/miroir-java/work/k6-catalog/2026-12-06T04-41-17-850Z/report.json). Mỗi phase giữ NDJSON, native k6 log, tài nguyên máy và Prometheus.

Chạy lại: `node load-tests/catalog/run.cjs --mode=breakpoint --duration=60 --confirm=120`. Chỉ chạy một bài tại một thời điểm.
