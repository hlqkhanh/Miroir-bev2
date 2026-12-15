const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

const root = path.resolve(__dirname, '..');
const latest = JSON.parse(fs.readFileSync(path.join(root, 'work/login-nginx-tuning/latest.json')));
const directory = latest.directory;
const reportPath = path.join(directory, 'comparison.json');
const report = JSON.parse(fs.readFileSync(reportPath));
assert.equal(report.status, 'completed');
assert.equal(report.tuning, true);
assert.deepEqual(report.runs.map(run => run.label), [
    'A1-old', 'B1-old', 'A1-new', 'B1-new',
    'B2-new', 'A2-new', 'B2-old', 'A2-old',
]);
assert.equal(report.fixtureUsersDeleted, 1000);
assert.equal(report.fixtureUsersRemaining, 0);
assert.equal(report.finalNginxProfile, 'new');

function quantile(values, percentile) {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const position = (sorted.length - 1) * percentile;
    return sorted[Math.floor(position)]
        + (sorted[Math.ceil(position)] - sorted[Math.floor(position)]) * (position % 1);
}

function counts(rows, field) {
    return rows.reduce((result, row) => {
        if (row[field] != null) result[row[field]] = (result[row[field]] || 0) + 1;
        return result;
    }, {});
}

const rowsByLabel = {};
for (const run of report.runs) {
    const rows = fs.readFileSync(path.join(directory, run.label, 'requests.jsonl'), 'utf8')
        .trim().split('\n').map(JSON.parse);
    assert.equal(rows.length, 1000);
    assert.equal(new Set(rows.map(row => row.index)).size, 1000);
    assert.equal(rows.filter(row => row.success).length, run.successful);
    assert.equal(run.datasetSha256, report.datasetSha256);
    assert.equal(run.nginxConfigSha256, report.nginxProfiles[run.nginxProfile].sha256);
    assert.equal(run.issuedTokenVerified, true);
    assert.ok(run.healthAfter.every(item => item.status === 200));
    if (run.mode === 'B') assert.deepEqual(run.targetCounts, { 5101: 500, 5102: 500 });
    const connects = rows.filter(row => Number.isFinite(row.connectedMs))
        .map(row => row.connectedMs - row.dispatchMs);
    run.clientConnectLatencyMs = {
        count: connects.length,
        p95: quantile(connects, .95),
        over2000ms: connects.filter(value => value > 2000).length,
        over5000ms: connects.filter(value => value > 5000).length,
    };
    rowsByLabel[run.label] = rows;
}

report.aggregate = {};
for (const profile of ['old', 'new']) {
    for (const mode of ['A', 'B']) {
        const runs = report.runs.filter(run => run.nginxProfile === profile && run.mode === mode);
        const rows = runs.flatMap(run => rowsByLabel[run.label]);
        const successful = rows.filter(row => row.success);
        report.aggregate[`${profile}/${mode}`] = {
            requests: rows.length,
            successful: successful.length,
            failed: rows.length - successful.length,
            successPercent: successful.length / rows.length * 100,
            successP95Ms: quantile(successful.map(row => row.ms), .95),
            statusCounts: counts(rows, 'status'),
            errorCounts: counts(rows, 'error'),
        };
    }
}
report.successDeltaPercentagePoints = report.aggregate['new/A'].successPercent
    - report.aggregate['old/A'].successPercent;
fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));

const f = value => Number(value).toFixed(2);
const relative = path.relative(root, directory).replaceAll('\\', '/');
const perRunTable = report.runs.map(run =>
    `| ${run.label} | ${run.successful}/1.000 | ${run.failed} | ${f(run.successLatencyMs.p95 / 1000)} | ${f(run.wallSeconds)} | ${run.resources.peakHostCpuPercent}% |`
).join('\n');
const aggregateTable = Object.entries(report.aggregate).map(([key, value]) =>
    `| ${key} | ${value.successful}/${value.requests} | ${f(value.successPercent)}% | ${f(value.successP95Ms / 1000)} | ${JSON.stringify(value.statusCounts)} |`
).join('\n');
const errors = report.runs.map(run =>
    `- ${run.label}: HTTP=${JSON.stringify(run.statusCounts)}, errors=${JSON.stringify(run.errorCounts)}; upstream connect-timeout events=${run.nginx.upstreamConnectTimeoutEvents}, no-live-upstreams=${run.nginx.noLiveUpstreamEvents}; recovery=${f(run.recoveryDelayMs)}ms.`
).join('\n');
const conclusion = `Cấu hình mới đạt ${report.aggregate['new/A'].successful}/2.000 login qua Nginx, so với ${report.aggregate['old/A'].successful}/2.000 ở control cũ; chênh lệch ${f(report.successDeltaPercentagePoints)} điểm phần trăm. Gọi trực tiếp hai API: old/B ${report.aggregate['old/B'].successful}/2.000, new/B ${report.aggregate['new/B'].successful}/2.000. Đọc cùng từng lượt lặp; hai lượt mỗi cấu hình chưa đủ để khẳng định cải thiện ổn định hoặc ý nghĩa thống kê.`;
const markdown = `# Miroir — kiểm chứng Nginx 5s / max_fails 3 (09/12/2026)

## Kết quả

${conclusion}

| Cấu hình / đường đi | Thành công | Tỷ lệ thành công | p95 thành công (s) | HTTP status (0 = transport failure) |
| --- | ---: | ---: | ---: | --- |
${aggregateTable}

## Từng lượt

| Lượt | Thành công | Thất bại | p95 thành công (s) | Burst (s) | CPU host peak |
| --- | ---: | ---: | ---: | ---: | ---: |
${perRunTable}

## Thiết kế đối chứng

- Old: proxy_connect_timeout=2s, max_fails=1. New: 5s và 3. fail_timeout giữ 3s; read/send timeout 300s, next_upstream_tries 2, không bật non_idempotent.
- A: 1.000 POST qua gateway fixture 5001. B: 500 POST trực tiếp 5101 và 500 trực tiếp 5102, xen kẽ cùng vòng dispatch. Không client retry/ramp-up; deadline 90s.
- Cùng đúng 1.000 account/document/password hash BCrypt cost 12 trong cả 8 lượt, checksum trước/sau. Dữ liệu bài trước đã dọn nên chạy lại control cũ với cùng cohort mới thay vì so hai cohort khác nhau.
- Cùng JAR, ba JVM/PID, heap, DB/index; không thêm email index. Chỉ hai giá trị Nginx thay đổi. Reload và nginx -t/-T được xác nhận theo profile, thứ tự counterbalanced như bảng. 12 login warmup tuần tự trước mỗi lượt, cooldown 20s; không health polling trong burst.
- Mongo fixture local, load generator/Java/Docker trên cùng máy ${report.logicalCpus} logical CPU. Không tạo account hay chạy burst trên Atlas. Không đại diện kết quả production hoặc sustainable RPS.
- p95 chỉ tính login thành công, được tính từ raw requests (aggregate là pooled percentile). Khi request bị loại sớm, p95 thấp hơn không chứng minh nhanh hơn. HTTP 502 và NON_JSON_RESPONSE có thể cùng mô tả một request, không cộng đôi số lỗi.
- Nginx không nằm trên đường B; old/B và new/B là control độ biến động backend theo thời gian. Đổi đồng thời hai tham số không tách riêng hiệu ứng timeout với max_fails.

## Lỗi và phục hồi

${errors}

CPU bão hòa và latency trực tiếp còn cao; kết quả phân biệt đường ingress Nginx/Docker Desktop/host.docker.internal với localhost trực tiếp, chưa quy lỗi riêng binary Nginx hoặc riêng BCrypt. Chưa có CPU profile hay packet trace. Thay hai tham số không tự tăng năng lực CPU hoặc số login xử lý nhanh.

## Pilot và kiểm chứng tool

Pilot đầu lưu tại work/login-nginx-tuning/2026-12-09T09-36-36-966Z-3a7bacaa: A1-old có 118 thành công, 841 HTTP 502, 41 ECONNRESET; sau burst gateway health còn 502 trong khi API trực tiếp 200. Harness dừng vì yêu cầu health phục hồi ngay. Không gộp pilot thiếu các control vào aggregate.

Đã sửa bước sau tải: ghi health ngay sau burst rồi đợi phục hồi tối đa 30s, lưu từng lần kiểm tra. Không thay cách gửi request, deadline hay số liệu burst; áp dụng đều cho mọi case. Mỗi case trong bài hoàn chỉnh xác nhận token dùng được và ba health trả 200. Đã xóa ${report.fixtureUsersDeleted} account test, còn ${report.fixtureUsersRemaining}.

## Logs và chạy lại

- Tool: tools/login-ab.cjs với LOGIN_NGINX_TUNING=true; yêu cầu tools/start-distributed.ps1 -Fixture. Analyzer: tools/summarize-login-nginx-tuning.cjs.
- [comparison.json](../${relative}/comparison.json): checksum/config/các case/cleanup; mỗi thư mục case có requests.jsonl (1.000 dòng), report.json, resources.jsonl, monitor.log, nginx.log. Không ghi password/JWT.
- nginx-old.conf và nginx-new.conf là snapshot; runner.log và backend-api/worker logs lưu trong cùng run directory. results.csv dùng xem nhanh.
- Dataset SHA256: ${report.datasetSha256}.
- Artifact SHA256: ${report.artifactSha256}.
- Cấu hình cuối giữ 5s/max_fails 3 theo yêu cầu. Runtime live/UI được xác nhận riêng sau khi phục hồi Atlas, không tính vào load test.
`;
fs.writeFileSync(path.join(directory, 'REPORT.md'), markdown);
fs.writeFileSync(path.join(root, 'docs/LOGIN_NGINX_TUNING.md'), markdown);
fs.writeFileSync(path.join(directory, 'results.csv'), [
    'case,profile,mode,success,failed,p95_success_ms,burst_seconds,status_counts,error_counts',
    ...report.runs.map(run => [run.label, run.nginxProfile, run.mode, run.successful, run.failed,
        run.successLatencyMs.p95, run.wallSeconds,
        JSON.stringify(run.statusCounts), JSON.stringify(run.errorCounts)]
        .map(value => `"${String(value).replaceAll('"', '""')}"`).join(',')),
].join('\n'));

const cvPath = path.join(root, 'docs/MIROIR_CV.md');
const marker = '## 11. Bổ sung 09/12/2026 — kiểm chứng tuning Nginx';
const cv = fs.readFileSync(cvPath, 'utf8').split(`\n\n${marker}`)[0];
fs.writeFileSync(cvPath, `${cv}\n\n${marker}

- Tăng proxy_connect_timeout từ 2s lên 5s và max_fails từ 1 lên 3; giữ fail_timeout=3s và backend/index/BCrypt cost 12.
- Xây dựng matched experiment 8 burst, cùng 1.000 account/checksum, hai lượt A và hai lượt B mỗi profile; kiểm tra JAR, PID, dữ liệu và index không đổi. Ghi raw HTTP/transport errors, CPU/JVM, upstream logs, recovery và token validation; tự dọn 1.000 account.
- ${conclusion}
- Bằng chứng: [LOGIN_NGINX_TUNING.md](LOGIN_NGINX_TUNING.md), [raw comparison](../${relative}/comparison.json). Pilot lỗi bước recovery được giữ riêng, không cộng vào kết quả đối chứng.
- Không ghi tuning đã giải quyết 1.000 login qua Nginx hoặc tăng capacity nếu vẫn có lỗi; chưa thay backend, thêm index, CPU profile hay đo production.

> Evaluated Nginx connection-timeout and passive-failover tuning through eight matched 1,000-login bursts, preserving backend and dataset checksums and recording ingress failures, backend latency, resource saturation, and recovery behavior.
`);
console.log(JSON.stringify({ directory, aggregate: report.aggregate,
    deltaPercentagePoints: report.successDeltaPercentagePoints }, null, 2));
