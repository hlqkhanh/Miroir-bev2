# Transactional Outbox cho Catalog Cache Invalidation

Triển khai ngày 13/12/2026 trên kiến trúc Spring Boot modular monolith + MongoDB + Redis + worker hiện tại. Không thêm RabbitMQ/Kafka hay service riêng.

## Vấn đề giải quyết

Trước đây, invalidation của catalog cache (`miroir:catalog:<db>:v4:generation`) chỉ dựa vào `CatalogCacheInvalidationListener` (Mongo driver `CommandListener`) cùng cờ RAM `pendingInvalidation` trên từng JVM. Nếu một API commit MongoDB thành công nhưng **sập trước khi `SET generation` tới Redis** (hoặc sập khi Redis tạm đứt), các API còn lại tiếp tục phục vụ payload cũ cho đến hết soft TTL (30–33s, tối đa 90–93s hard TTL với SWR).

## Thiết kế và luồng hoạt động

```text
API write (@Transactional mongoTransactionManager)
  ├── Ghi entity (products / inventory / orders / shops / shop_owners / product_reviews)
  ├── MongoCatalogCacheOutbox.recordInvalidation() → INSERT catalog_cache_outbox (status=pending)
  └── COMMIT MongoDB (nguyên tử: commit cùng nhau hoặc rollback cùng nhau)
        ├── Fast path: CatalogCacheInvalidationListener → xoay generation ngay nếu API còn sống & Redis OK
        └── Safety net: WorkerSchedule.catalogCacheOutbox (mỗi 1s)
              → ProcessCatalogCacheOutboxUseCase.runPending() (KHÔNG mở @Transactional)
              → claimBatch(): updateMulti nguyên tử gắn workerToken + workerLeaseUntil (60s), tối đa 100 dòng/lô
              → RedisCatalogReadCache.invalidateNow(): SET generationKey <UUID mới> (1 lần cho cả lô)
              → Thành công: completeBatch() (fencing theo workerToken + leaseUntil > now) → status=completed
              → Thất bại/Redis lỗi: failBatch() → status=pending, attempts+1, backoff 2s..60s
```

### Phân tách module DDD

- `miroir-application`: `CatalogCacheOutboxPort`, `CatalogCacheInvalidator`, `ProcessCatalogCacheOutboxUseCase` (không phụ thuộc Spring Data/Mongo/Redis/Micrometer).
- `miroir-infrastructure`: `MongoCatalogCacheOutbox` (dùng chung `MongoTemplate` để tham gia đúng Mongo transaction/session hiện hành; xuất metric `miroir.catalog.cache.outbox.events`), `RedisCatalogReadCache.invalidateNow()`, và hỗ trợ `expireAfterSeconds` trong `MongoStore.ensureIndexes`.
- `miroir-start`: `CatalogCacheConfig` (tự bật khi `CATALOG_CACHE_ENABLED=true` và `CATALOG_CACHE_OUTBOX_ENABLED=true`; `disabled()` khi cache tắt), `WorkerSchedule.catalogCacheOutbox`, và inject `CatalogCacheOutboxPort` vào 9 Mongo repositories.

### Phạm vi các đường ghi được phủ

Outbox được ghi trong cùng Mongo transaction của các repository ảnh hưởng public catalog:

- `MongoProductRepository`: `save`, `delete`, `clearImage`, `clearVariantCost` (`products`)
- `MongoInventoryRepository`: `reserve`, `restore` (`products`)
- `MongoOrderRepository`: `insert`, `save` (`orders`)
- `MongoShopRepository`: `save` (`shops`)
- `MongoAccountRepository`: đổi trạng thái `shop_owners` (`shop_owners`)
- `MongoAccountMaintenanceRepository`: `removeCatalog`, `closeShop`, đóng tài khoản `shop_owner` (`products`, `shops`, `shop_owners`)
- `MongoSubscriptionRepository`: `saveActivation`, `saveRenewal`, `saveMigration` (`shop_owners`)
- `MongoBillingRepository`: `saveOverdue` (set `suspendedAt`), `savePaid` (unset `suspendedAt`) (`shop_owners`)
- `MongoFeedbackRepository`: `saveSummary` (`product_reviews`)

### Chi tiết an toàn quan trọng

- **Không gây vòng lặp listener:** `CatalogCacheInvalidationListener` theo dõi mọi `commitTransaction`. `ProcessCatalogCacheOutboxUseCase` cố ý **không** gắn `@Transactional` và `catalog_cache_outbox` không nằm trong tập `COLLECTIONS` của listener, nên thao tác claim/complete/fail trên worker không kích hoạt invalidation thừa.
- **Gom lô (Batch coalescing):** Tối đa 100 bản ghi outbox đến hạn trong một lượt chỉ gọi `SET generationKey` **1 lần** duy nhất.
- **Fencing & crash recovery:** Worker chết sau claim sẽ được thu hồi khi `workerLeaseUntil < now`; worker cũ tỉnh lại không thể `completeBatch` hoặc `failBatch` đè lên `workerToken` mới. Nếu worker chết sau khi xoay generation nhưng trước khi mark `completed`, lần thử lại sẽ xoay sang một UUID mới khác (chỉ gây miss dư, không phục hồi dữ liệu cũ).
- **Indexes (`mongo-indexes.json`):** `id` (unique), `{status, nextAttemptAt}`, `{status, workerLeaseUntil}`, `{workerToken, status}`, và TTL index `{completedAt}` (`expireAfterSeconds: 604800`, tự dọn bản ghi hoàn tất sau 7 ngày).

## Cấu hình (`.env.example`)

| Biến | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `CATALOG_CACHE_OUTBOX_ENABLED` | `true` (khi cache bật) | Bật/tắt ghi outbox |
| `CATALOG_OUTBOX_WORKER_INTERVAL_MS` | `1000` | Chu kỳ worker quét outbox (ms) |
| `CATALOG_OUTBOX_BATCH_SIZE` | `100` | Số dòng tối đa mỗi lô gom |
| `CATALOG_OUTBOX_LEASE_SECONDS` | `60` | Thời hạn lease mỗi lượt claim (giây) |
| `CATALOG_OUTBOX_MAX_BATCHES_PER_RUN` | `10` | Giới hạn số lô mỗi lượt scheduler |

## Kiểm chứng & giới hạn

- **Đã kiểm chứng (13/12/2026):**
  - `tools/verify-architecture.ps1`: **765 file Java đạt**.
  - `./mvnw.cmd -B verify`: **2.216 tests** (2.108 executed passed, 0 failure, 0 error; 108 Mongo/Redis integration tests skipped do Docker Desktop/Mongo fixture chưa chạy). Trong đó `CatalogCacheOutboxTest` đạt **5/5** (gom lô 5 nguồn → 1 rotation, phục hồi sau giả lập API sập, Redis outage + backoff `2s/4s` + phục hồi, hết lease + fencing, `invalidateNow()` cooldown và validation tham số).
- **Cần chạy khi bật Docker/Mongo fixture local:**
  - `CatalogCacheOutboxMongoTest` (kiểm chứng atomic commit/rollback trong MongoDB replica-set transaction, 2 worker claim rời nhau không trùng, fencing lease trên Mongo thật, không lặp listener và TTL index `completedAt`) với `MIROIR_TEST_MONGO_URI=mongodb://127.0.0.1:27029/?directConnection=true`.
- **Giới hạn:** Không bắt được writer trực tiếp vào MongoDB ngoài ứng dụng Java; nếu API sập trước listener, độ trễ đồng bộ phụ thuộc chu kỳ worker (`1s`) và tính sẵn sàng của Redis; vẫn giữ TTL làm lớp bảo vệ cuối.
