# Kiểm thử DDD refactor — 2026-12-03

Đây là báo cáo vòng refactor aggregate ban đầu. Vòng refactor workflow bảo trì tiếp theo, cùng kết quả kiểm thử mới hơn, được ghi tại [DDD_MAINTENANCE.md](DDD_MAINTENANCE.md).

Các kết quả dưới đây được chạy với jar cuối cùng của lần refactor. Log và baseline nằm trong `work/`; giữ lại để đối chiếu, không chứa cấu hình Atlas/provider thật trong báo cáo này.

| Kiểm tra | Kết quả | Bằng chứng |
| --- | --- | --- |
| Baseline trước refactor | 52 test, 0 lỗi, 0 skipped | `work/ddd-baseline-verify.log` |
| Maven `clean verify` sau refactor | **108 test, 0 failures, 0 errors, 0 skipped** | `work/ddd-final-verify.log`, `work/ddd-test-summary.json`, surefire XML trong các module |
| Kiến trúc | Qua kiểm tra 283 main Java source file và test ranh giới model/repository | `tools/verify-architecture.ps1`, `DddBoundaryTest` |
| Format Java | Google Java Format AOSP, 4 spaces; dry-run không còn thay đổi | `work/ddd-format-files.txt` |
| API trước/sau | **70 tình huống HTTP khớp** | `work/ddd-parity/summary.json`, `before.json`, `after.json`, `work/ddd-parity-run.log` |
| E2E browser | **34 nhóm luồng qua**, không có runtime/server error ngoài lỗi lazy chunk chủ động tạo để thử recovery | `work/ddd-e2e/summary.json` và các `*-results.json` |
| Router | **5 kiểm tra qua** | `work/ddd-e2e/routing-results.json` |
| Dữ liệu sau E2E | **4 kiểm tra qua**: trạng thái hủy/trả hàng, tồn kho ròng, task billing đúng actor/product, polling không tính usage hai lần | `work/ddd-e2e-run.log` |
| Cấu hình/schema | Toàn bộ 6 POM và resource/index definition giữ nguyên; không xóa source file cũ | `work/ddd-change-manifest.json` |
| Smoke với cấu hình thật | Health và đọc catalog thành công ở 5003; Socket.IO lắng nghe 5004; runtime jar khớp SHA-256 với jar đã test | `work/ddd-live-smoke.json`, `work/live-server-process.json` |

## Test nghiệp vụ đáng chú ý

- Checkout đồng thời không bán vượt tồn; cùng idempotency key không tạo hai batch/đơn. Lỗi khi tạo đơn rollback tồn, ưu đãi và batch claim.
- Hủy hoặc nhận hàng trả chỉ hoàn tồn một lần, kể cả hai request đồng thời. Use case chặn truy cập sai customer/shop ngay cả khi được gọi trực tiếp.
- Hai yêu cầu trả hàng đồng thời không phân bổ vượt lượng đã mua. Hai refund disputes đồng thời chỉ tạo một vụ đang hoạt động.
- Quy tắc Order/payment, hết hạn, welcome discount, cart quantity, số tiền/overflow, trạng thái không hợp lệ và lịch tháng cuối tháng.
- Billing settlement chỉ tính delta ảnh, giữ giá/cycle lúc đăng ký task, không rebind task cũ khi subscription đổi; commission có điều chỉnh âm; invoice không lấy ledger hai lần; paid invoice không bị worker cũ đánh quá hạn.
- Mapper giữ `_id`, unknown metadata, snapshot, trường vắng mặt và `null` tại các trường tương thích đã kiểm tra.
- Catalog có giá thập phân; Excel tạo/sửa sản phẩm và nhập cost dùng model Product, giữ `_id`, `createdAt`, thuộc tính mở rộng và tồn kho hiện tại; workbook không hợp lệ không tạo sản phẩm từng phần.
- Chat kiểm tra thành viên, nội dung và preview; duplicate không thêm tin hoặc tăng unread lần hai; tin nhắn song song không mất lượt unread.
- Account giữ pending approval của shop owner, yêu cầu mật khẩu theo vai trò, complete/skip profile theo hợp đồng cũ.

## API parity

Harness `tools/ddd-http-parity.cjs` chạy `before.jar` và jar mới lần lượt trên hai database clone chỉ ở localhost, worker tắt, socket tắt. Nó dọn đúng hai database của chính lần chạy, không dọn fixture gốc và không chạm Atlas.

So sánh chính xác HTTP status, JSON shape, message lỗi, số tiền và trạng thái nghiệp vụ. Chỉ chuẩn hóa thời gian và ID do hệ thống sinh. JWT được kiểm tra chữ ký với secret test rồi so claims đã chuẩn hóa thời gian/ID; media ID ngẫu nhiên từ adapter test được chuẩn hóa riêng. Đây là đối chiếu bản Java trước/sau DDD, không phải chạy lại toàn bộ quá trình so Node với Java trước đó.

Các nhóm được đối chiếu: đăng nhập/đăng ký/profile, chat và duplicate/read, catalog, cart, checkout cash/bank và idempotency, hủy đơn, thanh toán, chuyển trạng thái giao hàng, returns/refund, dispute/reply/resolution/admin appeal, owner/admin Product và Shop, decimal price, bank settings, Billing profile/grant/invoice.

## E2E browser

Chạy `miroir/scripts/frontend-routing-e2e.cjs` với frontend production build hiện có và proxy tới Java test profile 5001/5002. Assertion của các suite `main`, `extra`, `lifecycle`, `accounts`, `bank`, `verify-data` được giữ nguyên. Các report JSON cuối cùng được sao chép về `miroir-java/work/ddd-e2e/`.

Các luồng gồm customer login/onboarding/catalog/detail/cart/address/checkout/chat/favorite/review/return; shop product management, trả hàng/hoàn tiền và payment proof; admin customer/shop/plan/report; mobile catalog; password reset; styling và try-on qua adapter giả lập. Test sử dụng Mongo replica set local 27029, fake Gemini/PiAPI ở 5020 và fake media/mail boundary. Kết quả này **không xác nhận chất lượng hoặc availability hiện tại của provider thật**.

## Chạy lại

```powershell
# Trong miroir-java, với JDK 21
docker start miroir-ddd-tests-20261202
$env:MIROIR_TEST_MONGO_URI='mongodb://127.0.0.1:27029/?directConnection=true'
./mvnw.cmd -B clean verify
./tools/verify-architecture.ps1
node tools/ddd-http-parity.cjs
```

Browser regression còn cần fake provider `tools/browser/providers.cjs`, launcher `tools/start-browser-e2e.ps1` và frontend production build mà harness source sử dụng. Các bài test có thay đổi dữ liệu chỉ chạy trên fixture local; không thay URI bằng Atlas.

## Runtime và giới hạn xác nhận

Backend thật cổng 5003/5004 đã được thay bằng jar cuối đã qua test, giữ `WORKERS_ENABLED=false` và `MONGO_INITIALIZE_INDEXES=false` theo launcher live-check đang dùng. Frontend dev 5174 tiếp tục chạy. Không thay ingress production, không kích hoạt thêm worker, không migrate schema và không thực hiện thanh toán/AI task trả phí trong lần refactor.

Baseline executable và source nằm tại `work/ddd-baseline-20261203`; jar của live runtime trước khi khởi động lại được lưu thêm tại `work/ddd-live-before.jar`. Test không thể chứng minh mọi dữ liệu lịch sử hoặc mọi tổ hợp provider đều đúng; báo cáo liệt kê rõ phạm vi đã chạy. Các workflow bảo trì và query/metadata còn dùng Store/Map được ghi trong `DDD_REFACTOR.md`.
