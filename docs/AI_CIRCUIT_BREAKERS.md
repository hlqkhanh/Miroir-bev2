# Circuit Breaker cho Gemini, embedding và PiAPI

Triển khai 10/12/2026. Dùng Resilience4j core và Micrometer 2.4.0, gọi trực tiếp tại infrastructure adapter. Không dùng AOP annotation trên các adapter final; domain/application không phụ thuộc Resilience4j.

## Phạm vi

| Circuit | Nơi bảo vệ | Ngưỡng gọi chậm mặc định |
| --- | --- | --- |
| gemini_generation | Gemini recommend và generate | 45 giây |
| gemini_embedding | Gemini embedContent | 15 giây |
| gemini_image_analysis | Phân tích ảnh sản phẩm có structured output | 30 giây |
| gemini_image_embedding | Image embedding và query cho index ảnh | 20 giây |
| piapi_create | POST tạo task PiAPI | 45 giây |
| piapi_status | GET đọc task PiAPI | 10 giây |

Groq, Genlook, PayOS, email, vận chuyển, MongoDB và Redis không được bọc thêm circuit trong thay đổi này. Không đổi endpoint, command, database/schema, JWT, rate limit, payload provider hoặc response thành công.

## Cấu hình và luồng

`AiCircuitBreakerConfig` tạo một bean `AiCircuitBreakers`, inject vào cả `GenerativeAiAdapter` và `TryOnHttpAdapter` trong mỗi tiến trình. Mỗi API/worker có registry RAM riêng; không dùng Redis để đồng bộ circuit. Cả recommend và generate dùng chung circuit Gemini generation của tiến trình đó.

```text
Use case → port → adapter
  → circuit kiểm tra quyền gọi
       OPEN: không gửi HTTP
       CLOSED/HALF_OPEN được phép: HTTP/SDK hiện tại với timeout
  → ghi nhận kết quả HTTP trước retry/error mapping/fallback
  → giữ cách xử lý kết quả nghiệp vụ hiện tại
```

Mặc định: cửa sổ thời gian 60 giây; tối thiểu 10 HTTP attempts được thống kê; từ 50% lỗi hoặc 50% chậm thì OPEN. Chờ 30 giây; request tiếp theo kích hoạt HALF_OPEN với tối đa 3 phép thử. HALF_OPEN có thời gian chờ tối đa 180 giây; không có luồng nền tự gọi provider để thử. State transition có log an toàn chỉ gồm tên circuit và trạng thái.

Đây là ngưỡng khởi đầu, không phải kết quả tối ưu hóa từ production. `AI_CIRCUIT_*` trong `.env.example` cho phép chỉnh ngưỡng chung và thời gian gọi chậm từng operation. Launcher Docker chuyển các biến này vào cả hai API; worker đọc cùng cấu hình process. Đặt `AI_CIRCUIT_ENABLED=false` để vô hiệu hóa breaker khi cần rollback hành vi; thay env cần restart tiến trình. Giá trị cấu hình không hợp lệ bị từ chối khi khởi động.

## Phân loại lỗi

- HTTP 408/5xx và ApiFailure 5xx từ transport hiện tại (bao gồm timeout 504, lỗi kết nối 502) được tính là lỗi dependency.
- HTTP 400/401/403/404/409/422/429 không tính vào mẫu thành công hoặc thất bại: không dùng lỗi dữ liệu, quyền sở hữu, API key hoặc quota riêng để kết luận outage chung. Quota 429 giữ retry/error mapping cũ; Circuit Breaker không thay rate limiter.
- Lỗi lập trình không phân loại được và interruption đang gắn cờ thread bị bỏ qua. Không log exception message, URL có API key, prompt, email hoặc task ID vào sự kiện circuit.
- Circuit đo HTTP attempts, không đo toàn bộ use case. Một retry là một attempt riêng. Parse/validation nội dung sau HTTP 2xx vẫn dùng logic cũ; task async trả `failed`/code 10000 là kết quả task, không tự coi là lỗi kết nối để mở circuit status.

## Giữ nghiệp vụ hiện tại

- Gemini OPEN → AiFailure 503, retryable=true. Vòng retry dừng khi gặp circuit-open, không đổi thành lỗi 500 hay gọi provider dự phòng. Retrieval giữ catalog fallback khi embedding retryable; không tạo vector giả.
- Embedding vẫn có pacing/serialization hiện tại; khi circuit OPEN, bỏ qua pacing trước HTTP để không chờ thêm khoảng nghỉ cho một lời gọi sẽ bị từ chối. Thời gian đo circuit của embedding có cả pacing được phép thực hiện, không tính chờ lấy monitor.
- PiAPI tạo task OPEN → TryOnFailure 503 qua handler tập trung. Không tạo task mới, không đăng ký/settle billing từ một response giả.
- PiAPI status OPEN → giữ response pending tạm thời đúng cấu trúc fallback hiện tại. Task đã được provider nhận vẫn tồn tại; worker/browser có thể kiểm tra lại khi phục hồi. Không đổi pending thành failed và không settle quota khi chỉ bị gián đoạn status.
- Các lỗi quyền sở hữu task 409 và kết quả completed/failed giữ nguyên. Lỗi job embedding giữ hành vi báo job thất bại và giữ dữ liệu sản phẩm cần cập nhật; không thêm cơ chế queue/retry job mới.
- Giữ timeout và retry có sẵn, không thêm tầng Retry mới. PiAPI POST trước đây đã có tối đa hai HTTP attempts trên một số lỗi transport; thay đổi này giữ giới hạn đó, có thể dừng sớm nếu circuit mở. Circuit Breaker không giải quyết tính mơ hồ khi provider đã nhận POST nhưng response bị mất; không tuyên bố exactly-once hoặc đã bổ sung idempotency cho provider.

## Giám sát

Dashboard `Miroir — AI Circuit Breakers`, UID `miroir-ai-circuits`, ở Grafana cổng 3000. Có trạng thái theo operation/instance, tỷ lệ lỗi/chậm, HTTP attempt rate, số lời gọi bị từ chối và thời gian HTTP trung bình. Không gọi thời gian trung bình là p95. Tỷ lệ -1 nghĩa là chưa đủ mẫu; state gauge 1 nghĩa là trạng thái đó đang active.

Dashboard dùng hai API targets hiện có; worker xuất metrics tại cổng quản trị hiện tại và có log transition, chưa thêm worker vào Prometheus targets. Circuit OPEN không làm readiness của cả API DOWN; catalog/login vẫn phục vụ. Metric labels chỉ có tên circuit/trạng thái/kind và labels instance hiện có.

## Kiểm chứng và giới hạn

Bằng chứng lưu trong `work/ai-circuit-validation/`: focused/full Maven logs, test counts, architecture, live smoke, monitoring và runtime metadata. Tests gồm server HTTP localhost để xác nhận 503/timeout thực sự ngắt outbound, HALF_OPEN phục hồi/thất bại, giới hạn probe đồng thời, bỏ qua 4xx/429, isolation giữa operations/processes, retry/pending/task ownership và response 503 chuẩn. Fixture chỉ sử dụng key giả, không gọi API AI có phí.

Các kiểm tra live chỉ đọc health/metrics/catalog và đăng nhập bằng demo account hiện có; không test lỗi bằng cách phá provider/Redis/Atlas đang dùng. Có bản JAR và metadata rollback trước khi thay runtime. Không chạy thêm load 1.000 user.

Circuit Breaker không giới hạn concurrency, không hủy HTTP đang chạy và không thay timeout/Bulkhead. Bulkhead, circuit thanh toán/vận chuyển và distributed deployment production vẫn là phạm vi riêng.

Tham khảo: [Resilience4j CircuitBreaker](https://resilience4j.readme.io/docs/circuitbreaker), [Micrometer integration](https://resilience4j.readme.io/docs/micrometer).

## Kết quả triển khai localhost

Maven verify: 2.196 tests (17 test mới), 0 failure/error/skipped; architecture 749 file đạt. Live: 5 circuit/metrics checks + 9 frontend checks + 10 monitoring checks đạt. Artifact SHA256 7080DA9FC624BCE762ED74B27A2EAE8E24B6BFA1CD1894882DD6367ED22F058B. Nginx 5003, API 5101/5102, worker 5103; không thêm target API hoặc môi trường test lâu dài. Dashboard: http://localhost:3000/d/miroir-ai-circuits. Log và báo cáo tổng hợp: work/ai-circuit-validation/validation.json. Lỗi builder waitDuration bị cấu hình lặp ở lần focused đầu đã được sửa trước khi triển khai, có regression test cấu hình khởi động.
