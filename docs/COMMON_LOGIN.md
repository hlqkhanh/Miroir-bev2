# Đăng nhập chung theo loại tài khoản

## Hành vi hiện tại

- `/login`, `/hero/login`, `/old/login`: chọn khách hàng hoặc chủ shop trước khi đăng nhập. `/shop/login` mở form với chủ shop được chọn sẵn.
- Một lần submit tạo một POST `/api/auth/login`, không tự thử admin/user/shop. Chọn sai loại trả 401, không tìm tài khoản ở collection khác để thử tiếp.
- `/admin/login` là trang riêng, một POST `/api/admin-auth/login`. Không cho chọn ADMIN trong API công khai chung.
- Giữ các API cũ `/api/user-auth/login`, `/api/shop-auth/login`, `/api/admin-auth/login` để tương thích client cũ. Không đổi MongoDB, schema, password hash hay token contract.

```json
{
  "email": "example@example.com",
  "password": "password",
  "accountType": "CUSTOMER"
}
```

`accountType` bắt buộc nhận đúng `CUSTOMER` hoặc `SHOP_OWNER`; thiếu, null hoặc giá trị khác trả 400. Command là record dữ liệu thông thường. Không dùng enum ordinal từ JSON, HttpField, InputField hoặc custom deserializer.

## Luồng

```text
Form chọn accountType
  → Nginx: cùng zone IP với các API login cũ
  → Jackson bind PublicLoginCommand
  → AuthRateLimitAdvice: quota email Redis chung, không có quota tổng login
  → IdentityController.login: kiểm tra accountType, chọn user hoặc shop
  → IdentitySupport.login → LoginAccountUseCase
  → AccountRepository.findByEmail(role, normalizedEmail)
  → BCrypt → Account.requireLoginActive
  → tạo token đúng tài khoản + đọc thông tin public của tài khoản
  → ResultMessage<AuthResponse>
  → frontend lưu đúng token và điều hướng
```

Một request không có nghĩa toàn bộ login chỉ có một MongoDB command: sau lượt tìm tài khoản để xác thực, luồng hiện tại còn đọc public profile để dựng response. Thay đổi này loại bỏ việc dò các collection khác; không thay cơ chế dựng profile đang dùng.

Hai tài khoản cùng email, kể cả cùng mật khẩu, được phân biệt bằng accountType. Tham số này chỉ chọn tài khoản để kiểm tra mật khẩu/trạng thái, không tự cấp quyền. Shop pending/inactive vẫn bị chặn. Token khách hàng/chủ shop không truy cập được API admin. Form admin dùng tài khoản admin hiện có; không thay đổi hoặc cấp thêm tài khoản admin.

## Rate limit và lỗi

Nginx giới hạn IP; Redis giữ quota email chung giữa API mới/cũ và giữa hai instance. Thay loại tài khoản không tạo thêm quota. OTP/quên mật khẩu giữ hạn mức tổng và subject như trước. Frontend hiển thị message chuẩn ngoài cùng của response, không biến 429/503 thành sai mật khẩu. Quên mật khẩu trên form dùng đúng loại tài khoản đang chọn.

## Bằng chứng

Log và JSON trong `work/login-selected-validation/`: full-verify, HTTP rate limit/OTP, HTTP chọn tài khoản cùng email, browser một POST desktop/mobile, message 401/403/429/503/network, build, runtime/monitoring. Các test tạo tài khoản/đổi password hash/duyệt shop chỉ chạy trên local fixture có guard URI/DB, dọn đúng ID/email sau test. Atlas chỉ dùng smoke login với tài khoản demo hiện có; không chạy lại 1.000 login.

Task 2 này không được thêm vào CV theo yêu cầu.

Kết quả cuối: 2.179 Java tests không failure/error/skipped; architecture 747 file đạt; 13 HTTP rate/OTP checks, 6 HTTP account-selection checks, 8 browser success cases (gồm admin), 22 browser error cases và một browser login thật đạt. Thêm 16 helper checks, 6 live smoke checks, 9 live frontend checks và 10 monitoring checks đạt; frontend build đạt với cảnh báo chunk lớn có sẵn.

Đã triển khai artifact SHA256 `69FAFA52BAAAD3DEA99D94E0052EE5B784EF713371C2528B91B4406F85FC75FD` lên cụm localhost 5003 → API 5101/5102 + worker 5103. Frontend chạy ở 5175. Account fixture được dọn; container fixture đã dừng; không thêm target Prometheus hoặc instance API chạy lâu dài. Báo cáo tổng hợp: `work/login-selected-validation/validation.json`.
