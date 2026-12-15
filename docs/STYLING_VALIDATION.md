# Kiểm thử Gemini, RAG và PiAPI — 03/12/2026

## Trạng thái mới nhất

| Phần | Kết quả |
| --- | --- |
| Key Gemini mới | Embedding thật thành công, 3072 chiều với `gemini-embedding-001`. |
| Generation Gemini | Sinh JSON hợp lệ với `gemini-3.5-flash`. |
| RAG application + Atlas + Gemini thật | **Qua**: 2 embedding mới, mode `vector`, 30 sản phẩm và 1 outfit, 1 lần generation thật thành công. Probe có đếm generation thành công, nên không đánh dấu catalog fallback là Gemini thành công. |
| HTTP `/api/stylist/recommend` | **Qua**: HTTP 200, mode `vector`, 30 sản phẩm, 2 ngữ cảnh outfit/2 fashion rule từ Atlas, trả 1 outfit. Các product ID tồn tại, đã publish, có variant còn hàng; response không chứa `costPrice`. |
| Event của phép thử | Được dọn theo marker riêng; HTTP test xóa đúng 2 event do nó tạo. |
| PiAPI happy path thật | Người dùng tự kiểm tra. Không tạo thêm task PiAPI trong lượt này. Hai task từ lượt trước vẫn được provider báo lỗi nội bộ 10000. |
| Kiểm thử Java mặc định | **52 tests**, 0 failure/error/skip, build sạch thành công. |

Gemini từng trả 503 “high demand” trong lần đầu chạy luồng RAG. Lượt chạy lại với cấu hình retry generation bằng 1, tương ứng mặc định runtime, đã qua. Probe không tự chuyển model hoặc sửa key để che lỗi. Môi trường thật có thể vẫn gặp lỗi tạm thời từ provider.

## Cấp gói theo yêu cầu người dùng

Người dùng yêu cầu cấp gói cao nhất cho tất cả shop. Đã dùng endpoint admin hiện có để cấp **Growth theo hình thức admin grant** cho 11 owner của 11 shop, không tạo giao dịch PayOS để thu tiền.

Một shop còn checkout Starter B 199.000đ đang PENDING, PayOS xác nhận amountPaid=0. Sau khi được hỏi, người dùng chọn giữ nguyên checkout và tạm bỏ qua shop này. Không hủy checkout hoặc cấp gói chồng cho owner đó.

Các grant là thay đổi được người dùng yêu cầu giữ lại, không được hoàn tác khi cleanup test. Có snapshot BSON trước/sau và audit trong `work/growth-upgrade-report.json`, `work/growth-before-*.bson`, `work/growth-after-*.bson`. Không lưu password hoặc secret trong snapshot.

## Test mới

`StylingWorkflowMongoTest` chạy trên database UUID riêng trong Mongo local, kiểm tra:

- Growth còn hạn được truy xuất; Starter, hết hạn, hết hàng, archived, sai giới tính hoặc vượt ngân sách bị loại.
- Không có Growth trả noMatch và không gọi generation.
- Outfit có sản phẩm trong catalog, không lộ giá vốn và chỉ ghi event cho sản phẩm được trả về.
- AI đưa product ID không tồn tại thì gửi yêu cầu correction; sai tiếp bị từ chối và không ghi recommendation event.
- Key Gemini không hợp lệ không bị báo là recommendation thành công.
- PiAPI 10000 trả lỗi phù hợp; task thất bại không tăng usedTryOns hoặc tạo billing entry.

`GenerativeAiAdapterTest` bổ sung trường hợp 503 high demand rồi trả generation hợp lệ sau retry.

Các test này dùng provider fixture để kiểm tra nhánh lỗi có thể lặp lại. Live probe và HTTP test phía trên gọi Gemini/Atlas thật, không thay bằng fixture.

## Chạy lại và bằng chứng

```powershell
./tools/test-live-providers.ps1 Gemini -IncludeGemini
./tools/test-live-providers.ps1 Rag -IncludeGemini
node tools/live-rag-http.cjs
```

- `work/live-provider-gemini.json`: embedding và JSON generation thật.
- `work/live-provider-rag.json`: full application workflow với generation thật được quan sát.
- `work/live-rag-http.json`, `work/live-rag-http-result.json`: HTTP và outfit kết quả.
- `work/styling-workflow-tests.log`: các test Mongo workflow.
- `work/tests-styling-full.log`, `work/test-counts.json`: 52 test mặc định.
- `work/piapi-readiness.json`: account endpoint xác thực thành công, thông tin số dư đã lọc, hai task cũ được nhận rồi thất bại 10000, consume=0 và log restored frozen points. Không chứa API key.

## Môi trường để tự test Virtual Try-On thật

Backend cấu hình thật: HTTP 5003, Socket.IO 5004, đọc `.env` backend cũ, workers và tự tạo index tắt. Frontend cần dùng endpoint này và tài khoản trên Atlas:

```powershell
cd D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir\frontend
$env:VITE_API_BASE_URL='http://127.0.0.1:5003/api'
$env:VITE_SOCKET_URL='http://127.0.0.1:5004'
npm run dev -- --host 127.0.0.1 --port 5174
```

Dừng phiên Vite đang chiếm cổng 5174 trước khi chạy lại. Cổng 5001/5002 thuộc môi trường E2E local có provider giả lập. Không dùng kết quả trên môi trường đó để xác nhận Virtual Try-On provider thật.
