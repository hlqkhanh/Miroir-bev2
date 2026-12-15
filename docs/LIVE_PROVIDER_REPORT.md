# Kiểm tra provider thật và Atlas — 02/12/2026

**Cập nhật 03/12/2026:** key Gemini mới đã qua embedding/generation; đã cấp Growth cho 11 shop theo yêu cầu, giữ nguyên một shop có checkout cũ theo lựa chọn của người dùng; RAG dùng embedding mới, Atlas Vector Search và generation thật đã qua cả application lẫn HTTP. PiAPI happy path do người dùng tự kiểm tra. Xem `docs/STYLING_VALIDATION.md`. Bảng dưới ghi lại kết quả của lượt 02/12 trước các cập nhật này.

Đã nạp trực tiếp cấu hình từ `miroir/backend/.env` vào process kiểm tra Java và Node. Report đã che secret; không lưu bản sao `.env` vào project Java. Java dùng adapter native, cùng Atlas và tài khoản provider của backend cũ.

## Kết quả thực tế

| Thành phần | Kết quả | Giới hạn/kết luận |
| --- | --- | --- |
| Atlas Java driver | Qua | Kết nối và đọc được DB hiện tại. Không chạy migration hoặc worker trên Atlas. |
| Atlas Vector Search | Qua | Ba index products/outfits/fashion_rules đều READY/queryable, 3072 chiều; self-search trả lần lượt 3/2/2 kết quả. |
| RAG theo điều kiện nghiệp vụ | Khớp Node | Cả ba ca không chỉ định giới tính/female/male trả 0 sản phẩm ở cả Node và Java. Có 13 owner active, 6 owner có gói trả phí còn hạn, nhưng **0 owner Growth đủ điều kiện Stylist**. Không suy rộng thành đã xác nhận RAG sinh outfit có kết quả. |
| Cloudinary thật | Qua | Upload ảnh, tải lại qua binary HTTP adapter, xóa các ảnh thử khi task đã kết thúc. |
| PayOS thật | Qua | Tạo một link 2.000đ, đọc trạng thái và hủy; không thanh toán. Kiểm tra lại thấy CANCELLED. Không tạo thêm link khi resume probe. |
| GHN sandbox thật | Qua với địa chỉ thử | Đọc tỉnh/quận/phường và nhận phí 42.900đ cho fixture 1.000g, giá trị hàng 100.000đ. Không tạo shipment. Đã sửa lỗi tên chính xác bị alias của địa bàn khác che khuất. |
| Địa chỉ shipping hiện lưu | Chưa hợp lệ | Thử dùng cấu hình địa chỉ đang lưu để gọi shipping-rates: cả Node và Java trả HTTP 400 “Vui lòng xác nhận đầy đủ khu vực giao hàng.” Cần thông tin địa bàn thực của shop để hoàn thiện cấu hình, không thể thay bằng một địa chỉ giả. |
| PiAPI thật | Chưa qua bước sinh ảnh | Hai task được chấp nhận và polling thật; sau xử lý đều trả mã **10000 / Internal error**. Task thứ hai dùng ảnh mẫu chính diện khác. Node đọc cùng task cũng nhận lỗi này; API Java/Node trả cùng response lỗi công khai. Chưa có ảnh đầu ra thật để xác nhận happy path. |
| Gemini | Bỏ qua theo yêu cầu người dùng | Trước khi bỏ qua, cùng key trong `.env` bị cả Node và Java từ chối với HTTP 400 “API key not valid”. Không tiếp tục gọi Gemini sau yêu cầu bỏ qua. |
| Genlook/Groq/Resend/GHTK | Chưa kiểm tra thật | Không có cấu hình tương ứng trong `.env` hoặc carrier config được sử dụng. Không đánh dấu các mục này là pass. |

Embedding dùng để self-search và so sánh RAG là vector đã lưu trên Atlas. **Chưa kiểm chứng embedding mới từ một prompt**, do Gemini được bỏ qua. Đúng dimension không chứng minh chất lượng semantic retrieval giữa các model khác nhau.

## Lỗi GHN đã sửa

GHN sandbox có bản ghi “Hà Nội” và “Hà Nội 02”; bản ghi thứ hai có alias “Hà Nội”. Bộ chọn trước đây gom tên chính xác lẫn alias, dẫn đến lỗi ambiguous dù có một tên chính xác duy nhất.

`CarrierHttpAdapter.unique` nay tìm tên chính xác sau normalize trước, rồi mới tìm alias nếu không có tên chính xác. Nhiều kết quả chính xác hoặc nhiều alias vẫn bị từ chối. Regression test xác nhận chọn đúng ProvinceID cho Hà Nội và từ chối alias thực sự mơ hồ. Cấu trúc API không thay đổi; đây là cải thiện trường hợp lỗi so với adapter Node cũ.

Payload PiAPI đã đối chiếu với [tài liệu Virtual Try-On chính thức](https://piapi.ai/docs/kling-api/virtual-try-on-api): model/task_type, nhóm ảnh và batch size. Chưa có bằng chứng cho thấy sửa payload Java sẽ giải quyết được mã lỗi nội bộ của provider; report giữ trạng thái chưa qua thay vì giả lập kết quả thành công.

## Đối chiếu HTTP trên DB thật

10 ca đọc có cùng status/body công khai: health, catalog mặc định, female, male, sort, search, outfits, payment plans, địa bàn v2 và trạng thái task PiAPI thất bại. Khi so sánh PiAPI, phần `raw` của provider được loại khỏi phép so sánh; các trường status/success/message/errorCode công khai được so sánh.

Các phép thử không nâng gói shop, không ghi đơn mua hàng, không kích hoạt subscription và không sửa dữ liệu nghiệp vụ Atlas. Phép tính GHN sử dụng bản config trong bộ nhớ với địa bàn thử lấy từ API GHN; không sửa địa chỉ shop đang lưu.

## Log và chạy lại

- `work/live-provider-read.json`: Atlas/Cloudinary, Gemini skipped.
- `work/live-provider-search.json`, `work/live-node-atlas.json`: đối chiếu retrieval với vector hiện có.
- `work/live-provider-actions.json`, `work/live-node-piapi.json`: trạng thái task thật, PayOS và cleanup.
- `work/live-provider-shipping.json`: tính phí GHN sau sửa lỗi.
- `work/live-http-parity.json`: 10 ca HTTP trên Atlas.
- `work/live-shipping-parity.json`: validation địa chỉ đang lưu ở hai backend.
- `work/live-provider-state.json`: ID task/link/asset thử để resume và cleanup, ngoài Git.

```powershell
./tools/test-live-providers.ps1 Read
./tools/test-live-providers.ps1 Search
./tools/test-live-providers.ps1 Shipping
./tools/test-live-providers.ps1 Actions
```

`Read` có upload ảnh thử; `Actions` có tạo task PiAPI/link PayOS nếu chưa có state. Đây là phép thử thật có thể sử dụng quota/tài khoản provider, không thuộc bộ JUnit mặc định. `Retry` giới hạn thêm một task với ảnh mẫu khác, đã được dùng trong lượt này; `Actions` resume task đã có. Gemini chỉ chạy khi chủ động thêm `-IncludeGemini`.

Server Java kiểm tra cấu hình thật dùng HTTP 5003 và Socket.IO 5004, worker và tự tạo index tắt. Launcher: `tools/start-live-check.ps1`. Frontend E2E cũ vẫn dùng server test riêng 5001/5002.
