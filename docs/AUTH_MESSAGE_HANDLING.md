# Frontend — giữ đúng message xác thực từ backend

Cập nhật 09/12/2026, chỉ sửa frontend-java. Không thay backend, Nginx, Redis quota, database hoặc password của tài khoản.

## Kết quả kiểm tra và thay đổi

Nhánh 429/503 chuẩn đã có kiểm tra dừng role probing ở bản rate limit trước. Lần rà này loại bỏ các đường khác có thể làm sai message:

- Hai trang login tự tạo lỗi `Invalid email or password` sau khi các role thất bại, làm mất message 401 gốc và có thể che message 403 của tài khoản user/admin.
- Adapter `readApiResult` gộp `result` vào view có thể để `result.message` ghi đè message chuẩn ở ngoài cùng của HTTP envelope.
- FE từng nối thông tin Retry-After trực tiếp vào message. Giờ giữ nguyên văn message và hiển thị hướng dẫn thử lại ở dòng riêng.

Luồng hiện tại:

```text
HTTP error → resultRequest/readApiResult giữ message chuẩn
           → authenticateAnyRole chỉ thử role tiếp khi 401/403
           → authErrorMessage lấy nguyên văn response.data.message
           → giao diện hiển thị message + dòng Retry-After riêng
```

`authenticateAnyRole` dùng chung cho `/login` và `/old/login`, giữ thứ tự admin → user → shop. Bất kỳ role nào thành công vẫn trả về đúng role/token và điều hướng như trước. 400/404/422/429/5xx hoặc lỗi mạng dừng ngay; không thử thêm role rồi đổi lỗi thành sai mật khẩu. Nếu tất cả đều thất bại, giữ lỗi 403 có ý nghĩa nếu có, còn lại giữ lỗi 401 backend cuối cùng; không tạo response giả.

`authErrorMessage` chỉ dùng fallback khi backend không có message dạng string hợp lệ: 429 báo quá nhiều request; 5xx báo server tạm thời không sẵn sàng; lỗi mạng có thông báo kết nối riêng. Validation tại client vẫn giữ nguyên text. Không hiển thị HTML 503 hay object thành message. Message 401 thực sự từ backend vẫn có thể là `Invalid email or password` đúng theo chính sách xác thực.

Adapter vẫn giữ shape của response thành công, resultKey và response legacy; thay đổi chỉ là ưu tiên message chuẩn ngoài cùng. Khi error envelope thiếu message, không lấy message bên trong result để giả thành thông báo credential.

Đồng bộ helper và Retry-After cho HeroAuthPage, AuthPage cũ, AdminLoginPage, ShopAuthPage và modal reset. Các alias `/admin/login`, `/shop/login` hiện chuyển tới login chung và được kiểm tra cùng luồng đó.

## Kiểm thử

- **33 kiểm tra logic**: mọi vị trí role với 400/404/422/429/500/503, giữ nguyên error object/message, success cho ba role, 401/403 fallback, network, message ưu tiên, Retry-After tách riêng, validation client, HTML/missing-message fallback và shape response cũ.
- **22 ca trình duyệt dùng response fixture**: hai trang login, mobile và alias admin/shop. Bao gồm 429/503 sau một hoặc hai 401; all-401 với message riêng; user 403; 400; HTML 503; mất kết nối. So sánh text UI với message backend nguyên văn, đếm đúng số API được gọi và kiểm tra không lộ message credential bên trong result.
- **1 ca đăng nhập thật**: tài khoản demo có sẵn qua Nginx 5003, nhận customer login 200 và điều hướng thành công. Không lưu token/password vào log.
- Chạy lại **4 ca browser rate-limit/OTP**, **11 helper assertions cũ**, **9 kiểm tra frontend live** đều đạt. Frontend production build đạt; cảnh báo chunk lớn vẫn là cảnh báo đã có.
- Không chạy lại Maven vì không đổi Java/JAR. Backend đang chạy vẫn cùng artifact từ đợt rate limit; không gửi OTP thật hay chạy load vào Atlas trong đợt này.

Tool và bằng chứng: `tools/verify-auth-messages.mjs`, `tools/verify-auth-messages-ui.cjs --live-login`, `work/auth-message-validation/unit.json`, `browser.json`, `browser.log`, `otp-regression.log`, `legacy-helper.log`, `live-frontend.log`, `frontend-build.log`. Ảnh kiểm tra: `work/auth-message-validation/429-exact-message.png`.
