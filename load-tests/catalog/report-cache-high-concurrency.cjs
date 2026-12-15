const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '../..');
const read = file => JSON.parse(fs.readFileSync(file));
const directory = process.argv[2] || read(path.join(root, 'work/cache-load-high-concurrency/latest.json')).directory;
const report = read(path.join(directory, 'comparison.json'));
assert.equal(report.status, 'completed');
assert.equal(report.mode, 'cached-only');
assert.equal(report.restoredCacheEnabled, true);
assert.equal(report.postValidation, 'passed');
const rows = report.runs.filter(row => row.label !== 'warmup');
assert.deepEqual(rows.map(row => row.vus), [400, 800, 1000]);
const beforeDirectory = read(path.join(root, 'work/cache-load-comparison/latest.json')).directory;
const beforeReport = read(path.join(beforeDirectory, 'comparison.json'));
assert.equal(beforeReport.artifactSha256, report.artifactSha256);
const baseline = beforeReport.runs.find(row => row.mode === 'cache-on' && row.vus === 200);
assert(baseline);
const fixture = read(path.join(directory, 'fixture.json'));
const previousFixture = read(path.join(beforeDirectory, 'fixture.json'));
assert.deepEqual(fixture.cases.map(row => [row.path, row.weight]), previousFixture.cases.map(row => [row.path, row.weight]));
const frontend = read(path.join(directory, 'post-frontend.json'));
const monitoring = read(path.join(directory, 'post-monitoring.json'));
assert.deepEqual(frontend.runtimeErrors, []);
assert.deepEqual(frontend.serverErrors, []);
assert.equal(monitoring.status, 'passed');
const f = (number, digits = 2) => Number.isFinite(number) ? number.toFixed(digits) : 'N/A';
const clean = row => row.errorRate < 0.01 && row.unfinished === 0 && row.dropped === 0;
const slo = row => clean(row) && row.p95Ms < 1000;
const resourceRows = [];
const failureDetails = [];
for (const row of rows) {
    const { before, after, samples } = read(path.join(directory, row.mode, row.label, 'resources.json'));
    const valid = samples.filter(sample => sample.host.processes?.length === 2);
    const cpu = index => {
        if (valid.length < 2) return null;
        const first = valid[0].host;
        const last = valid.at(-1).host;
        return (last.processes[index].cpuSeconds - first.processes[index].cpuSeconds)
            / ((last.at - first.at) / 1000) / report.logicalCpus * 100;
    };
    const metrics = [before, ...samples.map(sample => sample.metrics), after];
    const max = name => Math.max(...metrics.map(sample => sample[name]).filter(Number.isFinite));
    const resources = { vus: row.vus, k6CpuHostPercent: cpu(1), javaCpuHostPercent: cpu(0),
        minimumFreeMemoryMB: row.minimumFreeMemoryMB, maxHeapMB: max('heapBytes') / 1024 ** 2,
        maxMongoPoolInUse: max('poolInUse'), maxMongoWaiting: max('poolWaiting'),
        missingMetricSamples: samples.filter(sample => sample.metrics.unavailable).length };
    resourceRows.push(resources);
    const log = fs.readFileSync(path.join(directory, row.mode, row.label, 'k6.log'), 'utf8');
    const warnings = log.split(/\r?\n/).filter(line => line.includes('msg="Request Failed"'));
    failureDetails.push({ vus: row.vus, failedRequests: row.completed - row.successful,
        loggedRequestFailures: warnings.length,
        connectionRefused: warnings.filter(line => /actively refused|connection refused/i.test(line)).length,
        timeout: warnings.filter(line => /timeout|deadline exceeded/i.test(line)).length,
        otherWarnings: warnings.filter(line => !/actively refused|connection refused|timeout|deadline exceeded/i.test(line)).length,
        firstWarning: warnings[0] || null, lastWarning: warnings.at(-1) || null,
        firstWarningAt: warnings[0]?.match(/time="([^"]+)"/)?.[1] || null,
        lastWarningAt: warnings.at(-1)?.match(/time="([^"]+)"/)?.[1] || null });
    row.qualified = clean(row);
    row.withinOneSecondSlo = slo(row);
}
const all = [baseline, ...rows];
const best = [...rows].filter(clean).sort((a, b) => b.successfulRps - a.successfulRps)[0];
const localDate = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Saigon', year: 'numeric', month: '2-digit', day: '2-digit',
}).format(new Date(report.startedAt));
const table = [
    '| Luồng | Giây | RPS thành công trong cửa sổ | p50 ms | p95 ms | p99 ms | Request lỗi | Lỗi % | Chưa hoàn tất | Dropped | p95 < 1 giây và lỗi < 1% |',
    '| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |',
    ...all.map(row => `| ${row.vus}${row === baseline ? ' (lượt trước)' : ''} | ${row.seconds} | ${f(row.successfulRps)} | ${f(row.p50Ms)} | ${f(row.p95Ms)} | ${f(row.p99Ms)} | ${row.completed - row.successful} | ${f(row.errorRate * 100, 4)} | ${row.unfinished} | ${row.dropped} | ${slo(row) ? 'Đạt' : 'Không đạt'} |`),
].join('\n');
const mongoTable = [
    '| Luồng | Mongo command | Command / request k6 thành công | Cache hit | Miss | Coalesced | Redis error |',
    '| ---: | ---: | ---: | ---: | ---: | ---: | ---: |',
    ...rows.map(row => `| ${row.vus} | ${row.delta.mongoCommands} | ${f(row.mongoCommandsPerSuccess, 5)} | ${row.delta.hits} | ${row.delta.misses} | ${row.delta.coalesced} | ${row.delta.redisErrors} |`),
].join('\n');
const resourceTable = [
    '| Luồng | CPU k6 % toàn máy | CPU Java % toàn máy | RAM trống thấp nhất MB | Heap Java max MB | Mongo pool in-use max | Mongo chờ max | Mẫu metrics thiếu |',
    '| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |',
    ...resourceRows.map(row => `| ${row.vus} | ${f(row.k6CpuHostPercent)} | ${f(row.javaCpuHostPercent)} | ${f(row.minimumFreeMemoryMB, 0)} | ${f(row.maxHeapMB, 1)} | ${row.maxMongoPoolInUse} | ${row.maxMongoWaiting} | ${row.missingMetricSamples} |`),
].join('\n');
const perCase = [
    '| Luồng | Case | p95 ms | p99 ms |',
    '| ---: | --- | ---: | ---: |',
    ...rows.flatMap(row => Object.entries(row.perCase).map(([key, values]) =>
        `| ${row.vus} | ${key.match(/case:([^}]+)/)?.[1] || key} | ${f(values['p(95)'])} | ${f(values['p(99)'])} |`)),
].join('\n');
const failureTable = [
    '| Luồng | Request lỗi theo summary | Warning Request Failed | Connection refused | Timeout | Warning khác |',
    '| ---: | ---: | ---: | ---: | ---: | ---: |',
    ...failureDetails.map(row => `| ${row.vus} | ${row.failedRequests} | ${row.loggedRequestFailures} | ${row.connectionRefused} | ${row.timeout} | ${row.otherWarnings} |`),
].join('\n');
const start = rows[0].start;
const end = rows.at(-1).end;
const outside = rows.filter(row => row.delta.detailHits || row.delta.viewInserts)
    .map(row => `${row.vus} VUs: ${row.delta.detailHits} detail hit, ${row.delta.viewInserts} insert command shop_events`);
const throughputChangeFrom200Percent = (rows.at(-1).successfulRps / baseline.successfulRps - 1) * 100;
const totalCompleted = rows.reduce((sum, row) => sum + row.completed, 0);
const totalFailed = rows.reduce((sum, row) => sum + row.completed - row.successful, 0);
const md = [
    `# Catalog Redis — 400, 800 và 1.000 luồng — ${localDate}`,
    `Đã chạy tuần tự 400 → 800 → 1.000 VUs, mỗi mức giữ 120 giây. ${best ? `Throughput thành công cao nhất trong ba mức này là ${f(best.successfulRps)} RPS tại ${best.vus} VUs, p95 ${f(best.p95Ms)} ms.` : 'Không mức nào đạt tiêu chí lỗi/hoàn tất.'} Không coi mức cao nhất đã thử là trần tuyệt đối.`,
    '## Điều kiện đo',
    `Giữ nguyên JVM hiện có, không restart/deploy lại giữa các mức; cache Redis luôn bật. Artifact SHA-256 \`${report.artifactSha256}\`, API 5003, Socket.IO 5004, frontend 5175, MongoDB Atlas thật, Java heap tối đa 512 MB. k6 ${report.k6}, Windows ${report.logicalCpus} logical CPU và ${f(report.memoryGB, 1)} GB RAM. Warmup 15 giây không dùng để kết luận.`,
    'Giữ đúng URL/tỷ trọng bài trước: browse 40%, search 20%, filter 15%, page2 10%, shop 10%, outfits 5%. Một VU gửi request tiếp theo ngay khi request trước xong, không sleep, không đặt RPS mục tiêu. Đây là luồng HTTP hoạt động liên tục, không phải số người dùng thực hay một đợt request chỉ gửi một lần.',
    'Không dừng theo p95/lỗi/health/RAM; vẫn ghi các chỉ số. HTTP timeout 60 giây, drain tối đa 65 giây. Chỉ gửi GET catalog trong allowlist, không gọi chi tiết sản phẩm, checkout, thanh toán/AI hoặc sửa dữ liệu. Nếu công cụ phát tải lỗi thì ghi là giới hạn công cụ/máy, không tự kết luận backend đã đạt trần.',
    '## Kết quả', table,
    `Ba phase hoàn tất tổng cộng ${totalCompleted} request (gồm cả drain), trong đó ${totalFailed} request lỗi. Mức 1.000 VUs có throughput cao hơn mức 200 VUs tham chiếu khoảng ${f(throughputChangeFrom200Percent)}%, dù số luồng tăng 5 lần; đã có dấu hiệu throughput đi ngang trong cấu hình chung máy này. Không dùng mức 800 thấp hơn để khẳng định quy luật giảm đơn điệu, vì tài nguyên và traffic ngoài bài đo biến động.`,
    'RPS thành công chỉ tính request trả HTTP 200 và đúng contract trong 120 giây tạo tải. p95/p99/lỗi tính cả request hoàn tất trong phần drain. Chưa hoàn tất = started − completed; dropped là lượt chưa khởi chạy. Mốc p95 < 1 giây, lỗi < 1%, zero dropped/unfinished được dùng để phân loại kết quả, không dùng làm điều kiện dừng.',
    'Mức 200 VUs lấy từ lượt A/B trước, cùng artifact, URL, tỷ trọng và thời gian 120 giây. Khác thời điểm nên tài nguyên máy và traffic bên ngoài có thể khác; xem dữ liệu gốc của cả hai lượt.',
    'Lượt này chỉ đo khi cache bật. Cache tắt đã được đo ở 10, 50 và 200 VUs trong báo cáo A/B trước; chưa có phép đo cùng artifact với cache tắt ở 400, 800 và 1.000 VUs. Không coi các bài lịch sử khác artifact/thời điểm là A/B trực tiếp tại các mức đó.',
    '## Phân loại lỗi', failureTable,
    'Không loại lỗi kết nối khỏi tỷ lệ lỗi. Connection refused nghĩa là TCP connection không được chấp nhận tại thời điểm đó, không phải một response HTTP 500. Không đủ số liệu socket/accept backlog để khẳng định nguyên nhân chính xác; PID giữ nguyên và health sau tải thành công không có nghĩa mọi request trong tải đều thành công. Nếu warning và số lỗi summary không khớp, phần chênh lệch chưa được phân loại, không tự quy cho lỗi DB.',
    'Thời gian warning đầu/cuối (UTC+07, độ phân giải một giây): ' + failureDetails.map(row => `${row.vus} VUs: ${row.firstWarningAt || 'không có'} → ${row.lastWarningAt || 'không có'}`).join('; ') + '. Các warning trong lượt này tập trung ở đầu mỗi phase, khi các VU đồng loạt mở kết nối; vẫn giữ toàn bộ lỗi trong bảng.',
    '## MongoDB và cache', mongoTable,
    'Bộ đếm Mongo/cache là toàn instance, gồm cả drain và traffic ngoài bài đo; mẫu số command/request là request k6 thành công, không phải số chính xác dành riêng cho k6. Coalesced là dùng chung future trong JVM, không đồng nghĩa một lần Redis hit. Các phase dài hơn TTL 30–33 giây, bao gồm hết hạn và tải lại. Không có distributed lock.',
    outside.length ? 'Traffic ngoài workload chính quan sát được: ' + outside.join('; ') + '.' : 'Không thấy insert shop_events/detail hit trong các phase chính; điều này không loại trừ hoàn toàn traffic khác.',
    '## Tài nguyên và giới hạn', resourceTable,
    'CPU được ước lượng từ chênh lệch CPU time giữa mẫu đầu/cuối, chia số logical CPU. k6 và Java chạy chung máy, nên khi tăng VUs máy phát tải, JVM, Redis/Docker và các ứng dụng khác cạnh tranh CPU/RAM. RAM/heap/pool là mẫu định kỳ, không bảo đảm bắt được mọi đỉnh. Thiếu mẫu metrics không tự chứng minh API sập. Chưa đo CPU/RAM server Atlas.',
    'Nếu throughput không tăng tương ứng hoặc p95 tăng khi thêm VUs, chỉ kết luận có dấu hiệu bão hòa trong cấu hình đo chung máy này; cần máy phát tải riêng để tách giới hạn client khỏi backend. Không quy đổi RPS thành số người dùng và không cam kết production có cùng công suất.',
    '## p95/p99 theo case', perCase,
    '## Sau tải và dữ liệu gốc',
    `${frontend.checks.length} kiểm tra frontend và ${monitoring.checks.length} kiểm tra monitoring/security đều đạt; không có JavaScript runtime error hoặc HTTP 5xx trong bài UI sau tải. Backend giữ cache bật, frontend/Socket.IO vẫn hoạt động. Không thay đổi code nghiệp vụ, heap, index hay cấu hình cache để cải thiện số đo.`,
    `[API Grafana](http://localhost:3000/d/miroir-api?from=${start}&to=${end}) · [MongoDB Grafana](http://localhost:3000/d/miroir-mongodb-client?from=${start}&to=${end}).`,
    `Dữ liệu gốc: \`${directory}\`. Mỗi phase có k6.log, summary.json, resources.json; toàn lượt có JSON/CSV, fixture URL, kiểm tra payload và kết quả frontend/monitoring. Dữ liệu tham chiếu 200 VUs: \`${beforeDirectory}\`.`,
    '## Chạy lại',
    '```powershell\nnode load-tests/catalog/compare-cache.cjs --cached-only --concurrency=400,800,1000 --duration=120\nnode load-tests/catalog/report-cache-high-concurrency.cjs\n```',
    'Bài này không gọi API chi tiết để không tạo thêm lượt xem hàng loạt. Các key cố định được đọc lặp lại là tình huống thuận lợi cho cache; kết quả không áp dụng nguyên xi cho mọi request là key lạnh, nhiều ghi gây invalidation, Redis outage hoặc các luồng mua hàng.',
].join('\n\n') + '\n';
const summary = { ...report, baseline200: { directory: beforeDirectory, result: baseline }, resources: resourceRows, failureDetails,
    totalCompleted, totalFailed, throughputChangeFrom200Percent,
    highestMeasuredCleanRps: best?.successfulRps || null, highestMeasuredCleanConcurrency: best?.vus || null,
    frontendChecks: frontend.checks.length, monitoringChecks: monitoring.checks.length };
fs.writeFileSync(path.join(directory, 'high-concurrency-summary.json'), JSON.stringify(summary, null, 2));
fs.writeFileSync(path.join(directory, 'REPORT.md'), md);
fs.writeFileSync(path.join(__dirname, `reports/catalog-redis-high-concurrency-${localDate}.md`), md);
const columns = ['vus', 'seconds', 'successfulRps', 'p50Ms', 'p95Ms', 'p99Ms', 'errorRate', 'started', 'completed', 'unfinished', 'dropped', 'qualified', 'withinOneSecondSlo'];
fs.writeFileSync(path.join(directory, 'results.csv'), columns.join(',') + '\n' + rows.map(row => columns.map(key => row[key]).join(',')).join('\n') + '\n');
console.log(table);
console.log('REPORT', path.join(directory, 'REPORT.md'));
