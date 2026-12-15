# Miroir — các hạng mục tạm gác và quyết định giữ nguyên

Cập nhật 10/12/2026 theo các yêu cầu trong cuộc trò chuyện. Đây là ghi chú theo dõi, không phải lệnh triển khai. Chỉ tiếp tục phần đang hoãn khi người dùng yêu cầu; không tự khởi động lại bài tải hoặc gọi provider có phí.

## Đang tạm gác / chưa được yêu cầu triển khai

| Hạng mục | Trạng thái và phạm vi |
| --- | --- |
| Deploy production thực tế trong khi tiếp tục phát triển | Vừa tạm gác. Bao gồm chuẩn bị môi trường development/staging/production, domain/HTTPS, đóng gói release, CI/CD, rollback và backup/restore. Các nội dung này mới được thảo luận, chưa triển khai trong đợt hiện tại. |
| Hai server vật lý/VPS riêng và dự phòng toàn hệ thống | Mới thảo luận, chưa có yêu cầu triển khai hạ tầng thật. Hai API hiện là hai container trên cùng Docker Desktop; chưa có khả năng chịu lỗi cả máy chủ. Không nhầm với phần hai instance đã hoàn thành. |
| Chat/Socket.IO nhiều instance | Người dùng yêu cầu tạm tắt; tiếp tục giữ tắt frontend/backend/gateway. Chưa triển khai phát sự kiện xuyên instance hay bật lại chat. |
| RabbitMQ/message broker | Người dùng yêu cầu tạm gác khi tập trung vào nhiều instance/Redis. Job hiện lưu trong MongoDB và worker kiểm tra/claim; không tự thêm broker. |
| CircuitBreaker ngoài phạm vi AI và Bulkhead | Circuit Breaker cho Gemini generation/embedding và PiAPI đã được yêu cầu triển khai 10/12/2026; xem AI_CIRCUIT_BREAKERS.md. Bulkhead và circuit cho thanh toán/vận chuyển/email/DB chưa được yêu cầu triển khai. Rate limit login/OTP đã hoàn thành; login không còn quota tổng. |
| Các tối ưu frontend mở rộng | Từng tạm gác gói router/lazy load/prefetch/cache dữ liệu/loading; sau đó người dùng giới hạn ưu tiên router và tách admin/shop. Không coi toàn bộ gói năm bước là được phép triển khai tiếp. Cần đối chiếu code/test hiện tại trước khi kết luận từng phần đã hoàn tất; không tự mở rộng prefetch, cache dữ liệu hay lazy load 3D/báo cáo. |
| Test PiAPI Virtual Try-On thật thành công | Người dùng chọn tự test. Không tự tạo thêm task trả phí. Bằng chứng lịch sử: task được provider nhận nhưng lỗi nội bộ 10000; không báo đã có ảnh thành công. Xem STYLING_VALIDATION.md. |
| Nâng gói shop còn checkout Starter PENDING | Theo yêu cầu giữ checkout cũ và bỏ qua shop đó. Không tự hủy checkout hoặc nâng gói shop bị chặn; trạng thái lịch sử cần đọc lại trước thao tác mới. |

## Những quyết định giữ nguyên, không phải việc chờ làm

- Giữ MongoDB/database hiện có; phương án chuyển PostgreSQL đã được bỏ theo yêu cầu. Không tự lập migration PostgreSQL.
- Counter độ hot sản phẩm ở RAM từng instance; không chuyển bộ đếm hot sang Redis. Redis vẫn chia sẻ payload, generation và Redisson lock.
- Giữ API/chức năng hiện tại; chat là phần chủ động tắt. Frontend chỉnh trên bản sao frontend-java, không thay frontend gốc nếu chưa được yêu cầu.
- Không tự thêm index email, giảm BCrypt cost, virtual threads hoặc tuning login mới: mới có phân tích, chưa được yêu cầu thực hiện các thay đổi này.

## Các lần tạm gác đã được người dùng mở lại hoặc thay thế

| Hạng mục lịch sử | Trạng thái sau yêu cầu mới hơn |
| --- | --- |
| Gemini từng bỏ qua do key không hợp lệ | Sau đó người dùng cập nhật key; đã có báo cáo Gemini/RAG thật trong STYLING_VALIDATION.md. Không coi Gemini vẫn đang bị hoãn chỉ vì yêu cầu cũ. |
| Hai API + một worker qua Nginx từng hoãn | Sau đó đã được yêu cầu và triển khai. Redis/generation chung, hot counter riêng; chat tắt. |
| Dùng một instance trước để thêm Redis | Là bước chuyển tiếp đã được thay thế bởi hai API và một worker. |
| Distributed lock/single-flight | Đã đi qua các phiên bản theo yêu cầu; bản hiện tại dùng Redisson và stale-while-revalidate, không single-flight, cold timeout trả 503. Không phục hồi các cơ chế cũ chỉ vì đã từng thảo luận. |
| Tạm dừng load test | Người dùng đã nhiều lần yêu cầu tiếp tục; các đợt được yêu cầu đã hoàn tất và có log. Hiện không có bài load đang chờ tự chạy tiếp. |
| Nginx timeout và topology Docker network | Đã làm theo yêu cầu: 5s/max_fails 3; Nginx và hai API cùng Docker bridge. Xem LOGIN_NGINX_TUNING.md và LOGIN_DOCKER_NETWORK_AB.md. Không coi là hạng mục còn hoãn. |

## Việc hiện tại

Rate limit login/OTP đã hoàn thành; xem AUTH_RATE_LIMIT.md. Circuit Breaker cho AI được triển khai theo yêu cầu 10/12/2026; phần còn hoãn là Bulkhead, circuit các provider ngoài AI, production, RabbitMQ và chat. Các lượt load trước có log riêng, không còn bài tải tự chạy tiếp; không tự gửi thêm 1.000 login vào Atlas. Tài khoản demo được giữ theo yêu cầu người dùng, không đổi mật khẩu tài khoản chính.


Cập nhật 09/12/2026: bỏ quota tổng login theo yêu cầu; giữ Nginx IP và Redis email, OTP không đổi. Form login chung chọn loại tài khoản, admin đăng nhập riêng; xem COMMON_LOGIN.md. Không tự tiếp tục load test Atlas.

Cập nhật 10/12/2026: đã triển khai gợi ý thuộc tính từ ảnh có shop duyệt, worker image embedding và hybrid retrieval cho stylist; xem PRODUCT_IMAGE_AI.md. Còn bước đánh giá chất lượng trên tập ảnh đa dạng trước khi backfill toàn catalog, UI chọn vùng ảnh và tìm bằng ảnh tham khảo của người mua. Không tự chạy backfill hoặc thêm service vector riêng.
