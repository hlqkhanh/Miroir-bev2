# JMeter cho Miroir

Mở `catalog-continuous.jmx` trong JMeter 5.6.3. Cấu hình mặc định:

- 200 luồng, khởi tạo trong 1 giây, gửi liên tục trong 120 giây.
- Mỗi luồng chờ response rồi gửi tiếp; không sleep, không timer, không giới hạn RPS.
- Một GET `http://127.0.0.1:5003/api/catalog/products?page=1&limit=12`.
- Kiểm tra HTTP 200, JSON `success=true` và tồn tại `result.products`.
- Connect timeout 10 giây, response timeout 60 giây. Hết thời gian tạo tải, request đang chạy có thể cần thêm thời gian để kết thúc.
- Summary Report và Aggregate Report hiển thị thống kê. View Results Tree tắt để tránh giữ nhiều payload trong RAM.

Trong Thread Group, `${__P(threads,200)}` nghĩa là mặc định 200, `${__P(duration,120)}` là mặc định 120 giây. Có thể thay trực tiếp bằng số trong GUI. Nếu muốn dùng script để đổi tham số mỗi lần chạy, giữ nguyên các biểu thức này.

Chạy tải bằng CLI tại thư mục `miroir-java` (không chạy đồng thời với k6 hoặc một bài JMeter khác):

```powershell
./load-tests/jmeter/run-catalog.ps1
```

Đổi mức tải hoặc chạy lượt kiểm tra nhỏ:

```powershell
./load-tests/jmeter/run-catalog.ps1 -Threads 1 -DurationSeconds 5
./load-tests/jmeter/run-catalog.ps1 -Threads 200 -DurationSeconds 120
```

Mỗi lượt ghi JTL, log và HTML tại `work/jmeter/<timestamp>/`. Mở `html/index.html` để xem #Samples, Error %, p95/p99 và throughput. Lỗi response/assertion phải đọc trong kết quả; exit code của JMeter không tự bảo đảm mọi request đều thành công.

Grafana: `http://localhost:3000`, chọn đúng thời gian test. Theo dõi p95 API, pool MongoDB và số luồng chờ kết nối. Nếu máy phát tải hết RAM/CPU, không kết luận đó là giới hạn backend.

Bài này chỉ đọc một endpoint, khác hỗn hợp sáu case của bài k6 trước. Chưa gồm thời gian tải frontend/ảnh hoặc thao tác checkout. Số luồng không tương đương số người dùng thực tế.

Muốn gửi đúng 200 request trong một đợt: đổi Loop Count thành 1 và bỏ Specify Thread lifetime, giữ 200 threads/ramp 1 giây. Để thả gần cùng thời điểm, thêm Synchronizing Timer; đây là bài khác với cấu hình liên tục mặc định.
