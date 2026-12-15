# Browser E2E với Spring Boot — 02/12/2026

Đã kiểm tra frontend Miroir hiện tại qua Chrome headless, Java HTTP 5001, Socket.IO 5002 và MongoDB replica set local. Không sửa source frontend/backend Node để đạt kết quả. Các ca ghi chỉ tác động database fixture có hậu tố `_java`.

## Kết quả

| Suite | Nhóm kiểm tra qua | Nội dung |
| --- | ---: | --- |
| Main | 12 | Login customer/owner/admin; catalog/detail/cart; checkout và trừ kho; hủy/hoàn kho/khôi phục ưu đãi; xử lý đơn đến giao hàng và thu tiền; chat hai chiều thời gian thực; quản lý tồn kho; các màn hình admin. |
| Extra | 6 | Tạo sản phẩm có variant/upload ảnh; sửa giá và kiểm tra catalog; AI Stylist; thử đồ tạo task/polling/hiển thị kết quả; viewport mobile browser; OTP đổi mật khẩu và login lại. |
| Lifecycle | 7 | Favorite lưu qua reload rồi bỏ; review; tạo return cho đơn đã giao/đã trả tiền; shop xem/duyệt return; gửi bằng chứng; nhận hàng/hoàn kho/hoàn tiền; archive/publish sản phẩm. |
| Accounts | 4 | Signup và welcome offer; onboarding/profile số đo; tạo/sửa/xóa địa chỉ; logout/login lại. |
| Bank transfer | 5 | Checkout chuyển khoản và snapshot thông tin; upload biên lai; shop từ chối kèm lý do; khách gửi lại và shop xác nhận; reload thấy trạng thái paid. |
| **Tổng browser** | **34** | **Không có test fail, lỗi JavaScript hoặc HTTP 5xx trong lượt cuối.** |

Bổ sung 4 kiểm tra MongoDB/HTTP sau browser: đơn hủy/đơn giao/return refunded được lưu đúng; tồn kho ròng khớp toàn chuỗi giao dịch; task try-on gắn đúng user/product và settledCount=1; polling lại ba lần không tăng usedTryOns.

Các assertion kiểm tra dữ liệu MongoDB thật và trạng thái HTTP, không chỉ chụp giao diện. Screenshot kết quả thử đồ cũng đã được mở kiểm tra trực quan. Mỗi nhóm có nhiều thao tác, số 34 là số nhóm trong runner, không phải tổng click hoặc assertion.

## Lỗi đã sửa

1. **Tải ảnh sản phẩm cho try-on thất bại**: JDK HTTP client mặc định đề nghị h2c với origin HTTP/1.1 Vite; request không hoàn tất và native workflow trả `Could not download image`. Binary HTTP adapter dùng HTTP/1.1, tương ứng cách client Node trước đây tải ảnh. Đã thêm regression test kiểm tra không gửi header Upgrade và nội dung ảnh được nhận nguyên vẹn; E2E try-on đã chạy lại thành công.
2. **Socket connect khi chưa có actor gây NullPointerException**: thư viện có thể gọi connect listener khi thiếu actor sau bước auth thất bại. Adapter nay đóng kết nối trước khi chọn room nếu actor không phải user/shop. Socket smoke kiểm tra token sai bị từ chối và các kết nối hợp lệ vẫn nhận message; log không còn lỗi null actor.
3. **Test khởi động trước backend sẵn sàng**: test launcher chờ HTTP health; tránh ca login thất bại do server còn khởi động.
4. **Test fixture/selector**: reset stock chỉ áp dụng document có variants; selector phân biệt tên sản phẩm trong menu và nội dung; selector tương đối trong product card không yêu cầu tổ tiên main. Các lỗi này nằm ở test harness, không phải thay đổi chức năng sản phẩm.
5. **Navigation race trong bank runner**: sau khi nhận checkout response, test từng điều hướng sang chi tiết đơn trước khi frontend hoàn thành redirect thành công, gây timeout ngẫu nhiên. Runner nay đợi màn hình đặt hàng thành công trước bước kế tiếp; bộ runner đầy đủ đã chạy lại qua toàn bộ 34 nhóm.

Frontend từng dừng giữa một lượt chạy. Sau khi người dùng mở lại frontend, toàn bộ bộ kiểm tra được chạy lại; kết quả lỗi do gián đoạn không được tính là pass.

## Phạm vi xác nhận

Native Java điều phối HTTP/application/domain/Mongo transaction và Socket.IO thật. Gemini/PiAPI dùng HTTP server fixture local; Cloudinary và email dùng test adapter. Embedding cố ý nhận quota error để chạy catalog fallback trên Mongo local. Ảnh AI trả về là ảnh fixture; kết quả này xác nhận luồng tích hợp và ghi nhận usage, không xác nhận chất lượng AI hoặc provider thật.

Đây là kiểm chứng các luồng chính với dữ liệu xác định. Không suy rộng thành bảo đảm mọi trường hợp production; native mobile, Atlas Vector Search và provider thật vẫn cần kiểm tra riêng. Xem `docs/VALIDATION.md` cho đối chiếu API Node/Java và các gate còn lại.

## Log và tái chạy

- Runner: `node tools/browser/run-all.cjs`.
- Hướng dẫn môi trường: `tools/browser/README.md`.
- Tổng hợp: `work/e2e/summary.json`.
- Log console: `work/e2e/run-all.log`.
- Chi tiết: `results.json`, `extra-results.json`, `lifecycle-results.json`, `accounts-results.json`, `bank-results.json`, `data-checks.json` trong `work/e2e`.
- Screenshot và Chrome trace nằm cùng thư mục; `work` ngoài Git.
- Maven/JUnit: `work/tests.log`, các `target/surefire-reports`; 43 test, không lỗi hoặc skip.
