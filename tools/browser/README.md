# Browser E2E

Chỉ dùng database fixture localhost có tên kết thúc `_java`, được khai báo trong `work/test-state.json`. Runner reset giỏ hàng/đơn/return/chat/notification trong **database fixture này**; không dùng cho dữ liệu thật.

Cần source Node ở thư mục sibling `miroir`, dependencies backend/frontend đã cài, Chrome và Playwright test runtime tại `miroir/work/e2e-runtime/node_modules/@playwright/test`. `MIROIR_NODE_SOURCE` có thể đổi đường dẫn source. Node chỉ là công cụ test, backend đang được kiểm thử là Java.

Thứ tự chuẩn bị:

1. Tạo Mongo replica-set fixture local và `work/test-state.json` bằng công cụ compatibility.
2. Chạy `node tools/browser/providers.cjs` để mở HTTP provider giả lập trên localhost 5020.
3. Build rồi chạy `./tools/start-browser-e2e.ps1`; launcher chờ HTTP health trước khi kết thúc.
4. Chạy frontend Vite 5174 với `VITE_API_BASE_URL=http://127.0.0.1:5001/api` và `VITE_SOCKET_URL=http://127.0.0.1:5002`.
5. Chạy `node tools/browser/run-all.cjs`.

Runner thực hiện các suite theo thứ tự, kiểm tra UI qua Chrome thật, gọi Java HTTP/Socket.IO thật và kiểm tra MongoDB. Lỗi ở bất kỳ suite nào làm exit code khác 0. Screenshot, trace, trạng thái đăng nhập của tài khoản test và kết quả ở `work/e2e` (ngoài Git).

Provider HTTP giả lập cố ý trả quota error cho embedding để kiểm tra catalog fallback khi không có Atlas Vector Search; generation/try-on trả fixture xác định. Không dùng chế độ này để đánh giá chất lượng AI hoặc kết nối provider thật. Email và Cloudinary dùng adapter test profile; giao dịch chuyển khoản chỉ là ghi nhận thủ công trong DB local, không chuyển tiền.
