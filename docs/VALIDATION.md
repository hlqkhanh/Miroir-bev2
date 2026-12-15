# Tình trạng kiểm chứng migration — 02/12/2026

Backend Java đã build và chạy độc lập. Browser E2E các luồng chính đã chạy với frontend hiện tại và Java. **Chưa xác nhận sẵn sàng cutover production**: provider thật, native mobile và toàn bộ nhánh của 183 export chưa được kiểm chứng đầy đủ. Chưa chuyển traffic, webhook, frontend/mobile hoặc database production.

## Kết quả đã chạy

| Phạm vi | Kết quả | Bằng chứng local |
| --- | --- | --- |
| Maven reactor năm module | BUILD SUCCESS | `work/tests.log` |
| JUnit | 52 tests, 0 failure/error/skip; có MongoDB replica set thật | `work/tests-styling-full.log`, `work/test-counts.json`, các `target/surefire-reports` |
| Route runtime | 164/164 method/path từ source được đăng ký | `work/route-coverage.json` |
| Đối chiếu đọc/auth/catalog/location | 15/15 | `work/read-parity.json` |
| Đối chiếu shop/orders/returns/billing/admin | 26/26 | `work/expanded-parity.json` |
| Đối chiếu báo cáo/advice/fit/lỗi | 22/22 | `work/report-http-parity.json` |
| Đối chiếu HTTP ghi Node ↔ Java | 42/42 bước | `work/write-parity.json` |
| Template/import Excel HTTP | 3/3 | `work/workbook-parity.json` |
| Quên mật khẩu HTTP | 5/5 | `work/reset-smoke.json` |
| Socket.IO v4 | websocket, polling, phát message sau commit, idempotency, token sai đều qua | `work/socket-smoke.json` |
| Kiến trúc | 152 file Java qua kiểm tra hướng phụ thuộc và controller không gọi Store trực tiếp | `tools/verify-architecture.ps1` |
| Toàn vẹn source cũ | 583/583 file giữ nguyên SHA256 so với baseline | `work/source-integrity.json` |
| Browser E2E với Java | 34 nhóm kiểm tra qua, không có lỗi JavaScript hoặc HTTP 5xx trong lượt cuối | `work/e2e/summary.json`, screenshot và Playwright trace |
| Kiểm tra dữ liệu sau E2E | 4 invariant qua: trạng thái đơn/return, tồn kho, try-on settlement và polling không tính lượt lại | `work/e2e/data-checks.json` |
| Atlas/provider thật | Atlas 3 index, Cloudinary upload/download/delete, PayOS tạo/đọc/hủy, GHN sandbox tính phí đã qua; PiAPI happy path do người dùng tự kiểm tra | `docs/LIVE_PROVIDER_REPORT.md` |
| Gemini/RAG cập nhật 03/12 | Key mới, embedding mới, generation thật, RAG mode vector trả 30 sản phẩm/1 outfit, HTTP 200 | `docs/STYLING_VALIDATION.md` |

Các ca đối chiếu đọc dùng bản sao BSON mới của database reference local trước khi chạy; các ca ghi tạo tài khoản/shop/product riêng. UUID, BSON ID mới và mã đơn được ánh xạ giữa hai backend, JWT được kiểm tra chữ ký/claims, timestamp cho phép lệch tối đa 5 giây. Trường còn lại được so sánh; đây không phải so sánh chỉ HTTP 200.

42 bước ghi bao gồm đăng ký và duyệt owner, cấp gói, shop/bank settings, validation product, favorite, địa chỉ v2 cập nhật một phần, giỏ hàng, checkout và replay, hủy/hoàn kho, chuyển khoản bị từ chối rồi xác nhận, trạng thái giao hàng, hoàn trả một phần, bằng chứng vận chuyển/hoàn tiền, fit feedback và đánh giá sản phẩm.

JUnit có các trường hợp transaction rollback sau khi đã trừ kho, 20 checkout tranh một sản phẩm chỉ một ca thành công, 12 lần thêm giỏ đồng thời không mất số lượng, bảo toàn BSON `_id`/trường lạ, tạo index lặp, worker hết hạn chỉ hoàn kho một lần, giữ đơn chờ xác minh chuyển khoản; cùng kiểm tra billing settlement/activation/commission và tương thích JWT/bcrypt.

Các ca bổ sung xác nhận xóa owner kiểm tra mật khẩu, đóng shop và bỏ dữ liệu riêng tư nhưng giữ BSON identity/lịch sử đơn, đưa ảnh vào hàng đợi cleanup và ngắt room shop. Cleanup giữ ảnh còn được đơn hàng tham chiếu, xóa ảnh không còn dùng và lên lịch thử lại khi adapter lỗi.

Fixture từ Node kiểm tra 144 trường hợp fit, 27 outfit, 4 dashboard, 12 advice, 6 revenue. Đây là số fixture, không cộng thành số JUnit test method.

Provider được kiểm tra ở ranh giới xác định: HTTP multipart local thật, Gemini/Groq payload và xử lý JSON/quota, PiAPI/Genlook payload, GHN/GHTK địa bàn/cache/khối lượng, chữ ký webhook do PayOS Node SDK tạo và Java SDK xác minh (bao gồm dữ liệu bị sửa). Không có giao dịch PayOS hay lời gọi AI/Cloudinary/carrier thật trong bộ này.

## Phần cần hoàn tất trước cutover

1. Native mobile login/catalog/checkout/chat/try-on và xử lý URL ảnh/provider trên thiết bị thật.
2. Atlas và Gemini đã kiểm tra với embedding mới và outfit có kết quả sau khi cấp Growth; cần đánh giá thêm chất lượng gợi ý trên nhiều nhóm sản phẩm/ngân sách ngoài bộ ca đã chạy.
3. PiAPI happy path do người dùng tự kiểm tra; còn callback thanh toán thật, Genlook/Groq/Resend/GHTK khi có cấu hình. Chi tiết provider ở `docs/LIVE_PROVIDER_REPORT.md` và cập nhật tại `docs/STYLING_VALIDATION.md`.
4. Audit đủ các nhánh trong 183 export, đặc biệt concurrent return requests và job chạy lại sau restart. Tracker đã chỉ đích code native, trạng thái `NATIVE_IMPLEMENTED_REVIEW_REQUIRED` không phải chứng nhận parity cho từng export.
5. Ingress `/socket.io` cùng public origin, graceful shutdown, cấu hình production và chuyển worker/webhook sang duy nhất một backend. Cấu hình Nginx mới chỉ là file mẫu, chưa áp dụng.

## Khác biệt kỹ thuật cần biết

- Socket.IO chạy trong cùng JVM trên listener riêng (5002), HTTP Spring ở 5001; ingress ghép về public host hiện tại để client giữ URL. Chạy trực tiếp hai cổng cần cấu hình `VITE_SOCKET_URL` khi thử nghiệm local.
- `Store` dùng Mongo driver và Map, giữ schema/document cũ; chưa chuyển mọi context thành aggregate/repository có kiểu. Các service `*Support` gom các workflow liên quan, thay vì một class cho mỗi export JS.
- Giỏ hàng đọc/sửa/ghi dùng transaction để tránh mất cập nhật đồng thời; bản Java do đó yêu cầu replica set cho các thao tác này.
- JWT hiện xác minh HS256, đúng thuật toán token do source phát hành. Token được bên khác ký HS384/HS512 chưa được hỗ trợ hoặc xác nhận.
- Chuẩn response của malformed HTTP, CORS bị từ chối và giới hạn body của servlet có thể khác Express; không suy rộng các ca parity đã qua sang mọi request sai định dạng.
- Worker Java chạy tuần tự trong scheduler mặc định; cần kiểm tra thời gian chạy/thông lượng khi triển khai nhiều instance. Không tuyên bố đã có distributed scheduler/lock.

## Tái chạy

`./run.ps1 Verify` chạy JUnit. Đặt `MIROIR_TEST_MONGO_URI` local nếu muốn Mongo integration test không bị skip.

Các runner đối chiếu được lưu tại `tools/compatibility`. Chúng chỉ dùng Node như công cụ test reference và cần source Node ở thư mục sibling `miroir` (hoặc `MIROIR_NODE_SOURCE`), dependency đã cài, reference HTTP 5000, Java 5001, Socket.IO 5002, fixture state local. Không được trỏ launcher reference tới DB thật. Chạy nhóm đọc trước nhóm ghi; cần clone fixture mới trước khi so sánh đọc lại sau khi tạo ID khác nhau.

Browser suite được lưu tại `tools/browser`, chạy bằng `node tools/browser/run-all.cjs` sau khi chuẩn bị local provider fixture, Java test profile và frontend 5174. Xem `tools/browser/README.md` và `docs/E2E_REPORT.md`.

Các file `work` chứa dữ liệu test và log nên được giữ ngoài Git; test fixture JSON và test Java nằm trong source control của project để có thể build lại. Không dùng test profile, fake key hoặc Actuator mappings trong cấu hình production.
