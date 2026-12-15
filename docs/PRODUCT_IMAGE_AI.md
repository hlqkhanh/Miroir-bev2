# Gợi ý thuộc tính và tìm kiếm sản phẩm từ ảnh

Triển khai ngày 10/12/2026 trên Spring Boot + worker + MongoDB hiện tại. Chỉ sửa giao diện `frontend-java`; frontend gốc giữ nguyên. Không thêm Python service, Milvus, Elasticsearch hay RabbitMQ.

## Sử dụng

1. Mở sản phẩm trong trang quản lý shop, chọn ảnh chính rồi lưu như trước.
2. Khối **Gợi ý thông tin từ ảnh** hiển thị tiến độ của hai nhánh. Sản phẩm cũ chưa có job có thể bấm **Phân tích ảnh / thử lại phần lỗi**.
3. Khi có gợi ý, chỉnh nội dung nếu cần và đánh dấu từng trường muốn áp dụng. Mặc định không chọn trường nào.
4. Bấm **Áp dụng các trường đã chọn**, hoặc **Bỏ qua**. Nếu form có thay đổi chưa lưu thì lưu trước; nếu tab khác đã sửa sản phẩm, tải lại để tránh ghi đè.
5. Ảnh có nhiều món không rõ món chính: chọn/cắt một ảnh rõ sản phẩm và lưu lại. Chưa có công cụ vẽ vùng chọn ngay trong ứng dụng.

AI không tự sửa giá, tồn kho, size, số đo, chất liệu, thương hiệu, xuất xứ hoặc kết luận mặc vừa. Họa tiết chỉ hiển thị tham khảo; không thêm trường nghiệp vụ chính thức cho họa tiết.

## Luồng và trách nhiệm

```text
Upload media hiện tại → API lưu sản phẩm trong Mongo transaction
  → MongoProductRepository tạo/cập nhật image version và job bền vững
  → trả response hiện tại, không gọi Gemini trong request lưu

WorkerSchedule.productImages → ProductImageService.runPending
  → MongoProductImageWork.claim: token + lease 600 giây
  → tải ảnh từ host cho phép, giới hạn byte/pixel và chuẩn hóa JPEG
  → GeminiProductImageGateway.analyze → ProductImageSuggestions trong job
  → GeminiProductImageGateway.embed → imageEmbedding riêng trên sản phẩm
  → kiểm tra token/lease/image version khi lưu từng kết quả

Shop duyệt → ProductImageController.apply → ProductImageService.apply
  → quyền sở hữu + imageVersion + expectedUpdatedAt + trường được phép
  → ProductSupport.save với command chỉ chứa các trường đã chọn
  → dùng validation và invalidation cache hiện có
  → tạo job cập nhật text embedding hiện có

Stylist → RetrievalSupport
  → retrieval text/catalog hiện có + ProductImageSearch
  → MongoProductImageSearch tạo query vector cùng model/dimensions với ảnh
  → Atlas $vectorSearch trên imageEmbedding
  → ProductRankFusion hợp nhất theo RRF, rồi rerank/diversity hiện có
```

Domain chứa `ProductImageSuggestions` và `ProductRankFusion`. Application chứa các port có kiểu, command duyệt và orchestration. Infrastructure xử lý HTTP/JSON provider, Mongo document/index và lease. Controller dùng `@PreAuthorize`, `@AuthenticationPrincipal`, nhận command trực tiếp và trả `ResultMessage` có kiểu. Không thêm Map làm input nghiệp vụ mới.

Hai nhánh xử lý riêng kết quả/retry; implementation gọi lần lượt trong một lượt worker, không tạo hai job phải cùng thành công. Retrieval text và ảnh hiện cũng gọi lần lượt; chưa tuyên bố giảm latency stylist bằng thực thi song song.

## Dữ liệu, concurrency và retry

- Collection `product_image_jobs`: `_id=productId:version`, pipeline/model, trạng thái chung, `analysisStatus`, `embeddingStatus`, `reviewStatus`, suggestions, số lần lỗi, lịch thử lại, lease/token. Index due/lease và unique productId+version.
- Product: `imageAi` lưu URL/publicId/version/pipeline; thêm `imageEmbedding`, model, dimensions, source hash, version, updatedAt và usable. Giữ nguyên trường text `embedding` cũ.
- Deduplicate theo sản phẩm + URL/publicId ảnh + pipeline/model. Hash SHA-256 của ảnh chuẩn hóa được lưu làm provenance; chưa có cache kết quả toàn cục theo hash giữa nhiều sản phẩm. Thay nội dung tại đúng một URL/publicId cũ không được tự phát hiện: dùng URL/version upload mới khi thay ảnh.
- Worker renew trước/sau provider call. Job cũ hoặc token hết hạn không được ghi vector/gợi ý của ảnh khác. Kết quả vector và trạng thái ready được lưu trong Mongo transaction.
- HTTP 408/429/5xx và circuit-open được thử lại, tối đa 3 lần lỗi mỗi nhánh với lịch chờ trong DB (30/60 giây trước các lần tự thử tiếp); không ngủ giữ worker thread. Lỗi dữ liệu/quyền/model không tự retry vô hạn. Nút thử lại chỉ reset nhánh failed, giữ nhánh ready.
- Worker chết có thể làm provider được gọi lại sau lease: không cam kết exactly-once ở dịch vụ ngoài. Job và kết quả vẫn được fencing khi lưu.
- `queued/processing/completed` là trạng thái xử lý; completed không có nghĩa cả hai nhánh thành công. Xem từng branch `pending/ready/failed` và review `pending/applied/dismissed`.
- Vector chỉ usable nếu đã có phân tích xác nhận không mơ hồ. Không cần chờ shop duyệt metadata. Bỏ qua metadata không xóa vector ảnh hợp lệ.
- Chưa tự xóa lịch sử job; cần chọn retention trước khi backfill quy mô lớn. Chưa tự backfill catalog cũ.

## API bổ sung

| Method | Route | Tác dụng |
| --- | --- | --- |
| GET | `/api/shop-products/{id}/image-ai` | Đọc trạng thái hiện tại; result=null nếu chưa có job |
| POST | cùng route | Tạo job hoặc thử lại nhánh failed |
| POST | cùng route + `/apply` | Duyệt các trường đã chọn |
| POST | cùng route + `/dismiss` | Bỏ qua gợi ý |

Các route đều cần SHOP_OWNER và kiểm tra đúng shop. Apply yêu cầu `imageVersion`, `expectedUpdatedAt`, `fields` và có thể gửi `values` đã chỉnh. Fields cho phép: category, description, colors, styleTags, occasionTags. API cũ và envelope success/message/code/result giữ nguyên.

## Atlas và cấu hình

`tools/setup-product-image-indexes.cjs` mặc định chỉ inspect; `--apply` tạo các B-tree job và index ảnh nếu còn quota. Atlas hiện chạm giới hạn search index, nên đã **bổ sung path `imageEmbedding` vào `products_embedding_index`**, giữ nguyên path text `embedding` 3072 chiều và filter cũ. Đây là hai vector field riêng trong cùng search-index definition, không trộn vector hoặc thay dữ liệu text.

Runtime thử index ảnh riêng trước, rồi index sản phẩm hiện có nếu có imageEmbedding và queryable; cache kiểm tra readiness 30 giây. Chỉ gọi query embedding khi có index và sản phẩm có vector usable trong tập shop đủ điều kiện. Lỗi index/provider ảnh trả tập ứng viên ảnh rỗng, giữ retrieval cũ.

| Biến | Mặc định |
| --- | --- |
| PRODUCT_IMAGE_AI_ENABLED | true |
| PRODUCT_IMAGE_ANALYSIS_MODEL | gemini-3.5-flash-lite |
| PRODUCT_IMAGE_EMBEDDING_MODEL | gemini-embedding-2 |
| PRODUCT_IMAGE_EMBEDDING_DIMENSIONS | 768 |
| PRODUCT_IMAGE_ALLOWED_HOSTS | res.cloudinary.com |
| PRODUCT_IMAGE_WORKER_INTERVAL_MS | 5000 |
| PRODUCT_IMAGE_RETRIEVAL_ENABLED | true |
| MONGODB_PRODUCT_IMAGE_VECTOR_INDEX | products_image_embedding_index |
| MONGODB_PRODUCT_VECTOR_INDEX | products_embedding_index (fallback dùng chung index) |

Gemini key đọc từ cấu hình backend hiện có. Không đặt key trong frontend/URL/log. Khi đổi model hoặc số chiều phải cập nhật index/pipeline và tạo lại vector phù hợp; không chỉ đổi query model để tìm trong vector cũ.

Key hiện tại trả 404 với gemini-2.5-flash và đề nghị gemini-3.5-flash-lite; smoke test đã xác nhận model mới hoạt động. [Gemini embeddings](https://aistudio.google.com/docs/embeddings) mô tả đưa bytes ảnh vào embedContent và dùng ảnh/văn bản trong cùng không gian vector.

## An toàn và vận hành

- Download chỉ HTTPS ở exact host cho phép, không userinfo, không redirect; 8 MiB, tối đa 20 triệu pixel, chuẩn hóa cạnh tối đa 1600. Cloudinary được yêu cầu PNG trước khi đọc để hỗ trợ ảnh upload WebP. Local HTTP chỉ bật trong test profile.
- Tách circuit `gemini_image_analysis` và `gemini_image_embedding` khỏi circuit stylist/PiAPI. OPEN làm job hẹn thử lại, không làm hỏng thao tác lưu sản phẩm. Tham số chung theo `AI_CIRCUIT_*`; ngưỡng slow mặc định 30/20 giây.
- Stylist vẫn lọc shop active/gói Growth còn hiệu lực, published, availability, giá, gender và variant active/còn kho; vector chỉ tìm candidate. Checkout không đọc vector/cache để xác định giá hoặc tồn kho.
- JSON Schema và validation không bảo đảm AI đoán đúng. Chưa đánh giá độ chính xác trên tập ảnh thời trang đủ lớn, chưa có confidence được hiệu chuẩn hoặc benchmark chất lượng RRF so với baseline.
- Có thể tắt queue bằng PRODUCT_IMAGE_AI_ENABLED=false và nhánh retrieval bằng PRODUCT_IMAGE_RETRIEVAL_ENABLED=false rồi restart. Không cần xóa text index hoặc sửa dữ liệu nghiệp vụ để quay về luồng cũ.
- Tìm bằng ảnh tham khảo của người mua và backfill toàn catalog là bước sau, chưa tự chạy.

## Bằng chứng

Xem `work/product-image-validation/validation.json`, log Maven/frontend, `e2e.json`, `live-provider.json` và ảnh chụp UI. Test có DB/Redis local thực; E2E dùng Gemini HTTP fixture có kiểm soát lỗi; smoke thật dùng Gemini + Atlas với một mẫu tạm đã dọn. Đây là kiểm chứng tích hợp, không phải benchmark chất lượng tìm kiếm hay tải AI quy mô lớn.
