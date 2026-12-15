const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '../..');
const directory = process.argv[2] || JSON.parse(fs.readFileSync(path.join(root, 'work/cache-load-comparison/latest.json'))).directory;
const report = JSON.parse(fs.readFileSync(path.join(directory, 'comparison.json')));
const localDate = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Saigon', year: 'numeric', month: '2-digit', day: '2-digit',
}).format(new Date(report.startedAt));
assert.equal(report.status, 'completed');
assert.equal(report.restoredCacheEnabled, true);
const postFrontend = JSON.parse(fs.readFileSync(path.join(directory, 'post-frontend.json')));
const postMonitoring = JSON.parse(fs.readFileSync(path.join(directory, 'post-monitoring.json')));
const workloadValidation = JSON.parse(fs.readFileSync(path.join(directory, 'workload-validation.json')));
assert.equal(postFrontend.checks.length, 9);
assert.deepEqual(postFrontend.runtimeErrors, []);
assert.deepEqual(postFrontend.serverErrors, []);
assert.equal(postMonitoring.status, 'passed');
assert.equal(postMonitoring.checks.length, 10);
const rows = report.runs.filter(row => row.label !== 'warmup');
const off = rows.filter(row => row.mode === 'cache-off');
const on = rows.filter(row => row.mode === 'cache-on');
assert.equal(off.length, 4);
assert.equal(on.length, off.length);
for (const row of rows) {
    assert.equal(row.unfinished, 0, 'Unfinished requests: ' + row.label);
    assert.equal(row.dropped, 0, 'Dropped iterations: ' + row.label);
}
const f = (n, digits = 2) => Number.isFinite(n) ? n.toFixed(digits) : 'N/A';
const comparisons = off.map(before => {
    const after = on.find(row => row.label === before.label);
    return {
        label: before.label, seconds: before.seconds, concurrency: before.vus || null,
        targetRps: before.rate || null, before, after,
        throughputMultiplier: after.successfulRps / before.successfulRps,
        p95ReductionPercent: (1 - after.p95Ms / before.p95Ms) * 100,
        mongoCommandsPerSuccessReductionPercent: (1 - after.mongoCommandsPerSuccess / before.mongoCommandsPerSuccess) * 100,
    };
});
const historyDir = report.historicalDirectory;
const historical = ['vus-10', 'vus-50', 'confirmation-load-200'].map(label => {
    const source = JSON.parse(fs.readFileSync(path.join(historyDir, label + '.json')));
    const current = on.find(row => row.vus === source.concurrency);
    return { label, concurrency: source.concurrency, seconds: source.durationSeconds,
        successfulRps: source.successfulRps, p95Ms: source.p95Ms, errorRate: source.errorRate,
        currentLabel: current?.label, currentSuccessfulRps: current?.successfulRps,
        currentP95Ms: current?.p95Ms };
});
const primaryTable = [
    '| Tải | Giây | RPS thành công cache tắt | Cache bật | Tăng throughput | p95 tắt (ms) | p95 bật (ms) | Giảm p95 | Lỗi tắt / bật |',
    '| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |',
    ...comparisons.map(row => `| ${row.concurrency ? row.concurrency + ' VUs' : row.targetRps + ' RPS detail'} | ${row.seconds} | ${f(row.before.successfulRps)} | ${f(row.after.successfulRps)} | ${f(row.throughputMultiplier)}× | ${f(row.before.p95Ms)} | ${f(row.after.p95Ms)} | ${f(row.p95ReductionPercent)}% | ${f(row.before.errorRate * 100)}% / ${f(row.after.errorRate * 100)}% |`),
].join('\n');
const mongoTable = [
    '| Tải | Mongo command toàn instance / request k6 thành công (tắt) | Bật | Giảm | Product find tắt / bật | Cache hit / miss / coalesced toàn instance (bật) |',
    '| --- | ---: | ---: | ---: | ---: | ---: |',
    ...comparisons.map(row => `| ${row.concurrency ? row.concurrency + ' VUs' : row.targetRps + ' RPS detail'} | ${f(row.before.mongoCommandsPerSuccess, 4)} | ${f(row.after.mongoCommandsPerSuccess, 4)} | ${f(row.mongoCommandsPerSuccessReductionPercent)}% | ${row.before.delta.productFinds} / ${row.after.delta.productFinds} | ${row.after.delta.hits} / ${row.after.delta.misses} / ${row.after.delta.coalesced} |`),
].join('\n');
const caseTable = [
    '| Tải | Case | p95 cache tắt (ms) | Cache bật (ms) |',
    '| --- | --- | ---: | ---: |',
    ...comparisons.flatMap(row => Object.entries(row.before.perCase).map(([key, value]) =>
        `| ${row.label} | ${key.match(/case:([^}]+)/)?.[1] || key} | ${f(value['p(95)'])} | ${f(row.after.perCase[key]?.['p(95)'])} |`)),
].join('\n');
const historyTable = [
    '| Luồng | Giây bài cũ | RPS thành công cũ | p95 cũ (ms) | RPS cache mới | p95 cache mới (ms) |',
    '| --- | ---: | ---: | ---: | ---: | ---: |',
    ...historical.map(row => `| ${row.concurrency} | ${row.seconds} | ${f(row.successfulRps)} | ${f(row.p95Ms)} | ${f(row.currentSuccessfulRps)} | ${f(row.currentP95Ms)} |`),
].join('\n');
const resourceTable = [
    '| Cache | Tải | RAM trống nhỏ nhất (MB) | CPU k6 (% toàn máy, ước lượng) | CPU Java (% toàn máy, ước lượng) |',
    '| --- | --- | ---: | ---: | ---: |',
];
for (const row of rows) {
    const { samples } = JSON.parse(fs.readFileSync(path.join(directory, row.mode, row.label, 'resources.json')));
    const valid = samples.filter(sample => sample.host.processes?.length === 2);
    const cpu = index => {
        if (valid.length < 2) return null;
        const first = valid[0].host, last = valid.at(-1).host;
        return (last.processes[index].cpuSeconds - first.processes[index].cpuSeconds)
            / ((last.at - first.at) / 1000) / report.logicalCpus * 100;
    };
    resourceTable.push(`| ${row.mode} | ${row.label} | ${f(row.minimumFreeMemoryMB, 0)} | ${f(cpu(1))} | ${f(cpu(0))} |`);
}
const start = Math.min(...rows.map(row => row.start));
const end = Math.max(...rows.map(row => row.end));
const detailViews = off.find(row => row.rate).successful + on.find(row => row.rate).successful;
for (const row of rows.filter(row => row.rate)) {
    assert.equal(row.delta.viewInserts, row.successful, 'Observed view insert commands must match detail successes in this run');
}
const viewTable = [
    '| Cache | Request chi tiết thành công | Insert command shop_events | Product find |',
    '| --- | ---: | ---: | ---: |',
    ...rows.filter(row => row.rate).map(row => `| ${row.mode} | ${row.successful} | ${row.delta.viewInserts} | ${row.delta.productFinds} |`),
].join('\n');
const payloadTable = [
    '| Case | Phần tử trả về | Kích thước JSON (byte) |',
    '| --- | ---: | ---: |',
    ...workloadValidation.cases.map(row => `| ${row.case} | ${row.returnedItems} | ${row.responseBytes} |`),
].join('\n');
const extraDetailTraffic = rows.filter(row => !row.rate && row.delta.detailHits > 0)
    .map(row => `${row.mode}/${row.label}: ${row.delta.detailHits} detail cache hit, ${row.delta.viewInserts} insert command vào shop_events`);
const markdown = [
    `# So sánh tải catalog trước/sau Redis — ${localDate}`,
    '## Thiết kế phép đo',
    `Đo A/B trên cùng artifact SHA-256 \`${report.artifactSha256}\`, API 5003, Atlas thật, Java 21, heap tối đa 512 MB. Cache tắt rồi bật; restart trước mỗi biến thể và warmup 15 giây (không đưa vào bảng). ${report.k6}; cùng máy Windows ${report.logicalCpus} logical CPU, ${f(report.memoryGB, 1)} GB RAM. Không thay đổi code nghiệp vụ, index hay heap giữa hai biến thể; runner không sửa dữ liệu sản phẩm. Riêng lượt xem vẫn được ghi, và traffic ngoài bài đo không bị chặn. Có gián đoạn ngắn khi restart và Socket.IO kết nối lại.`,
    'Workload chính giữ đúng 6 URL và tỷ trọng bài cũ: browse 40%, search 20%, filter 15%, page2 10%, shop 10%, outfits 5%. Mỗi VU gửi request tiếp theo sau khi request trước hoàn tất, không sleep và không giới hạn RPS. 10 và 50 VUs giữ 60 giây, 200 VUs giữ 120 giây. Đây là các key cố định được lặp lại, không phải mỗi request một query/ID khác nhau.',
    `Chi tiết sản phẩm được đo riêng ở 5 request/giây trong 60 giây cho mỗi biến thể, cùng một ID. Bài đo tạo ${detailViews} lượt xem thành công trong analytics thật; không xóa hoặc bỏ qua việc ghi lượt xem. Không gọi checkout, thanh toán, AI hay sửa giá/tồn kho.`,
    'Mẫu payload lấy lại sau khi kết thúc các phase, xác nhận các danh sách không phải response rỗng. Đây không phải kích thước đo trên từng request và có thể khác nếu dữ liệu được writer khác cập nhật.', payloadTable,
    '## Kết quả A/B trên cùng bản JAR', primaryTable,
    'RPS chỉ tính request hoàn tất và đúng contract trong cửa sổ tạo tải. Request hoàn tất sau cửa sổ vẫn nằm trong p95 và tỷ lệ lỗi. Timeout request 60 giây, drain tối đa 65 giây. Tất cả mức trong bảng phải ghi rõ dropped và unfinished ở JSON; báo cáo này được tạo sau khi xác nhận cả hai đều bằng 0.',
    '## Tác động đến MongoDB và cache', mongoTable,
    'Mongo command là chênh lệch bộ đếm driver trước/sau từng phase, gồm cả drain; không đồng nghĩa một repository call. Bộ đếm là của toàn instance, còn mẫu số là request k6 thành công, nên tỷ lệ này là số quan sát chuẩn hóa và có thể gồm command từ traffic khác. Cache hit chi tiết vẫn ghi Mongo analytics insert, vì vậy tổng Mongo command không bằng 0. Cache lookup hit và coalesced được tách riêng; không gọi tất cả coalesced là Redis hit. TTL 30 giây + jitter tối đa 10% nên các lượt 60/120 giây bao gồm lần hết hạn và tải lại.',
    extraDetailTraffic.length ? 'Đã phát hiện traffic ngoài workload chính (workload chính không gọi API chi tiết): ' + extraDetailTraffic.join('; ') + '. Không quy tất cả bộ đếm Mongo/cache này cho riêng k6. Chỉ số latency, throughput và lỗi của k6 vẫn lấy từ chính các request do k6 gửi.' : 'Không thấy detail cache hit ngoài kịch bản chi tiết trong các phase workload chính; điều này không chứng minh tuyệt đối không có traffic khác.',
    'Đối chiếu phase chi tiết: mỗi request thành công vẫn tương ứng một insert command analytics trong lượt đo này. Số find bao gồm mọi lệnh find products của instance trong phase; một loader có thể đọc products nhiều lần nên không đồng nghĩa số cache miss.', viewTable,
    '## p95 từng nhóm request', caseTable,
    '## Đối chiếu bài đo cũ ngày 06/12', historyTable,
    'Bảng lịch sử để tham khảo: URL/tỷ trọng giống nhau nhưng khác artifact và thời điểm, dữ liệu/điều kiện mạng Atlas cũng có thể khác. Kết luận hiệu quả cache ưu tiên bảng A/B cùng JAR hôm nay. Số RPS lịch sử ở đây dùng successfulRps trong toàn cửa sổ, không dùng steady RPS 30 giây cuối để tránh trộn hai cách tính.',
    '## Tài nguyên và giới hạn', resourceTable.join('\n'),
    'CPU ước lượng từ chênh lệch CPU time giữa các lần lấy mẫu, chia số logical CPU; k6 và Java cùng máy nên máy phát tải có thể cạnh tranh tài nguyên với backend. RAM là mẫu định kỳ, không phải giá trị nhỏ nhất liên tục. Không có CPU/RAM máy chủ Atlas để kết luận chi tiết bottleneck DB.',
    'Kết quả chủ yếu chứng minh lợi ích của cache với các key được đọc lặp lại. Không suy ra cùng thông lượng khi mọi request là key lạnh, khi có nhiều ghi làm tăng generation, hoặc khi Redis lỗi. Không quy đổi thành số người dùng; chưa tìm trần tuyệt đối hay chạy soak test nhiều giờ. Request chi tiết vẫn phụ thuộc tốc độ ghi lượt xem MongoDB. Khi chạy, các app khác trên máy và traffic ngoài bài đo không bị khóa, có thể ảnh hưởng kết quả.',
    `Runtime cuối bài: cache bật tại API 5003, Socket.IO 5004, frontend 5175. Health đã xác nhận. Sau tải, 9 kiểm tra frontend trên Atlas thật và 10 kiểm tra monitoring/security đều đạt; không có JavaScript runtime error hoặc HTTP 5xx trong bài UI. [API Grafana](http://localhost:3000/d/miroir-api?from=${start}&to=${end}) · [MongoDB Grafana](http://localhost:3000/d/miroir-mongodb-client?from=${start}&to=${end}).`,
    `Dữ liệu gốc: \`${directory}\`. Mỗi phase giữ k6.log, summary.json và resources.json (metrics trước/sau và mẫu host). Không xuất NDJSON mọi metric để tránh overhead/file nhiều GB khi cache tăng RPS. Các Counter trong k6 ghi riêng completion trong cửa sổ đo. JSON tổng hợp và CSV được lưu cùng thư mục.`,
    '## Chạy lại',
    '```powershell\nnode load-tests/catalog/compare-cache.cjs\nnode load-tests/catalog/report-cache-comparison.cjs\n```',
    'Runner chỉ thao tác backend localhost 5003 đúng artifact và metadata hiện tại; cache được bật lại trong finally nếu bài dừng/lỗi thông thường. Không chạy song song với bài tải khác. Dừng cưỡng bức cả tiến trình Node hoặc tắt máy không bảo đảm finally chạy; khi đó kiểm tra runtime và bật lại bằng `./tools/start-live-check.ps1 -EnableCatalogCache` sau khi dừng đúng API instance.',
].join('\n\n') + '\n';
const summary = { ...report, comparisons, historical, detailViews, workloadValidation,
    postValidation: { frontendChecks: postFrontend.checks.length, monitoringChecks: postMonitoring.checks.length,
        runtimeErrors: postFrontend.runtimeErrors, serverErrors: postFrontend.serverErrors } };
fs.writeFileSync(path.join(directory, 'comparison-summary.json'), JSON.stringify(summary, null, 2));
fs.writeFileSync(path.join(directory, 'REPORT.md'), markdown);
fs.writeFileSync(path.join(__dirname, `reports/catalog-redis-${localDate}.md`), markdown);
const columns = ['mode', 'label', 'seconds', 'successfulRps', 'p50Ms', 'p95Ms', 'p99Ms', 'errorRate', 'started', 'completed', 'successful', 'unfinished', 'dropped', 'mongoCommandsPerSuccess'];
fs.writeFileSync(path.join(directory, 'results.csv'), columns.join(',') + '\n' + rows.map(row => columns.map(key => row[key]).join(',')).join('\n') + '\n');
console.log(primaryTable);
console.log('REPORT', path.join(directory, 'REPORT.md'));
