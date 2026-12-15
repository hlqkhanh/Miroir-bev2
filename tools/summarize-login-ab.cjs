const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const latest = JSON.parse(fs.readFileSync(path.join(root, 'work/login-ab/latest.json')));
const directory = latest.directory;
const reportPath = path.join(directory, 'comparison.json');
const report = JSON.parse(fs.readFileSync(reportPath));
assert.equal(report.status, 'completed');
assert.deepEqual(report.runs.map(run => run.label), ['A1', 'B1', 'B2', 'A2']);
assert.equal(report.fixtureUsersDeleted, 1000);
assert.equal(report.fixtureUsersRemaining, 0);
const quantile = (values, p) => {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const i = (sorted.length - 1) * p;
    return sorted[Math.floor(i)] + (sorted[Math.ceil(i)] - sorted[Math.floor(i)]) * (i % 1);
};
const allRows = {};
for (const run of report.runs) {
    const rows = fs.readFileSync(path.join(directory, run.label, 'requests.jsonl'), 'utf8')
        .trim().split('\n').map(JSON.parse);
    assert.equal(rows.length, 1000);
    assert.equal(new Set(rows.map(row => row.index)).size, 1000);
    assert.equal(rows.filter(row => row.success).length, run.successful);
    assert.equal(run.datasetSha256, report.datasetSha256);
    if (run.mode === 'B') assert.deepEqual(run.targetCounts, { 5101: 500, 5102: 500 });
    const connections = rows.filter(row => Number.isFinite(row.connectedMs))
        .map(row => row.connectedMs - row.dispatchMs);
    run.clientConnectLatencyMs = {
        sampleCount: connections.length, p50: quantile(connections, .5), p95: quantile(connections, .95),
        max: quantile(connections, 1), over2000ms: connections.filter(value => value > 2000).length,
    };
    allRows[run.label] = rows;
}
report.aggregate = {};
for (const mode of ['A', 'B']) {
    const runs = report.runs.filter(run => run.mode === mode);
    const rows = runs.flatMap(run => allRows[run.label]);
    const successes = rows.filter(row => row.success);
    report.aggregate[mode] = {
        measuredRequests: rows.length, successful: successes.length,
        failed: rows.length - successes.length,
        successPercent: successes.length / rows.length * 100,
        successLatencyP95Ms: quantile(successes.map(row => row.ms), .95),
        statusCounts: rows.reduce((counts, row) => { counts[row.status] = (counts[row.status] || 0) + 1; return counts; }, {}),
    };
}
report.conclusion = {
    ingressPathFailureEvidence: report.aggregate.A.failed > 0 && report.aggregate.B.failed === 0,
    backendLatencyConstraint: report.runs.filter(run => run.mode === 'B').every(run => run.successLatencyMs.p95 > 1000),
    scope: 'Separates the Nginx/Docker Desktop/host.docker.internal ingress path from direct localhost API access; does not isolate Nginx software from the bridge/network or profile BCrypt CPU time.',
    changesApplied: 'None to application, password cost, indexes, Nginx settings, JVM sizing or API runtime between cases.',
};
fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));
const format = value => Number(value).toFixed(2);
const table = report.runs.map(run => `| ${run.label} | ${run.mode === 'A' ? 'Nginx' : '500 trực tiếp mỗi API'} | ${run.successful}/1.000 | ${run.failed} | ${format(run.successLatencyMs.p95 / 1000)}s | ${format(run.wallSeconds)}s | ${format(run.dispatchSpanMs)} ms | ${run.resources.peakHostCpuPercent}% |`).join('\n');
const relative = path.relative(root, directory).replaceAll('\\', '/');
const connections = report.runs.filter(run => run.mode === 'B').map(run =>
    `- ${run.label}: client TCP-connect p95 khoảng ${format(run.clientConnectLatencyMs.p95)} ms; ${run.clientConnectLatencyMs.over2000ms}/1.000 connection callback sau 2 giây.`).join('\n');
const errors = report.runs.map(run => `- ${run.label}: HTTP status ${JSON.stringify(run.statusCounts)}; transport/parse errors ${JSON.stringify(run.errorCounts)}; log upstream connect timeout=${run.nginx.upstreamConnectTimeoutEvents}, no live upstreams=${run.nginx.noLiveUpstreamEvents}.`).join('\n');
const a = report.aggregate.A;
const b = report.aggregate.B;
const conclusion = report.conclusion.ingressPathFailureEvidence
    ? `Hai lượt B đều đăng nhập đủ 1.000/1.000 trong deadline 90s, trong khi A có tổng ${a.failed}/${a.measuredRequests} thất bại. Bằng chứng này đặt phần lỗi bổ sung ở đường Nginx/Docker Desktop → Windows host → API. Backend có thể xử lý dần đủ burst này khi đi trực tiếp, nhưng CPU vẫn bão hòa và latency còn cao. Chưa thể quy mọi lỗi cho riêng binary Nginx hoặc khẳng định đổi một timeout sẽ sửa được tất cả.`
    : `Kết quả cần đọc theo từng lượt; A thành công ${a.successful}/${a.measuredRequests}, B thành công ${b.successful}/${b.measuredRequests}. Không có cơ sở quy toàn bộ lỗi cho một thành phần. Xem raw request, connect latency, CPU và Nginx logs để phân biệt đường ingress với backend.`;
const markdown = `# Miroir — so sánh login A/B (09/12/2026)

## Kết luận

${conclusion}

## Thiết kế bài đo

- A: 1.000 POST login qua Nginx gateway 5001; Nginx phân phối tới hai API.
- B: 500 POST trực tiếp 5101 và 500 trực tiếp 5102, xen kẽ trong cùng vòng dispatch.
- Hai vòng counterbalanced: A1 → B1 → B2 → A2. Nghỉ 20 giây giữa các lượt, cùng 12 login warmup tuần tự qua ba target trước mỗi lượt. Không gửi health poll trong burst; health chỉ kiểm tra trước/sau.
- Cùng đúng 1.000 account/customer document, email, password/hash ngẫu nhiên, BCrypt cost 12, database và index. Login không thay đổi account document. Checksum dữ liệu được xác nhận trước/sau từng lượt.
- Cùng ba JVM, PID, artifact, heap và cấu hình Nginx; tool kiểm tra hash JAR/Nginx config và index definitions trước từng lượt.
- Không thêm email index hoặc đổi timeout. Fixture hiện không có index email, như Atlas đã kiểm tra trước đó.
- Client deadline 90s, không retry phía client, không ramp-up. Không phải 1.000 browser. Nginx vẫn giữ failover kết nối theo cấu hình cũ; đó không phải retry của load client.
- Một Node HTTP generator trên cùng máy với backend, Docker và Mongo fixture (${report.logicalCpus} logical CPU). MongoDB localhost replica set; không tạo account hoặc chạy load trên Atlas.
- Frontend/live runtime được phục hồi sau bài thử. 12 warmup mỗi lượt và các health/token probes không được tính trong 1.000 request đo.

## Kết quả từng lượt

| Lượt | Đường đi | Login thành công | Thất bại | p95 nhóm thành công | Thời gian burst | Dispatch span | CPU host peak |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
${table}

Tổng hai lần đo mỗi mode: A ${a.successful}/${a.measuredRequests} thành công (${format(a.successPercent)}%); B ${b.successful}/${b.measuredRequests} thành công (${format(b.successPercent)}%). Đây là 1.000 account được dùng lại cho mỗi lượt, không phải 4.000 account khác nhau.

**p95 A chỉ tính nhóm thành công.** Các request bị loại sớm làm A xử lý ít công việc hơn B; p95 A thấp hơn không chứng minh gateway nhanh hơn. Latency giữa hai mode không so sánh như hai bài cùng số authentication hoàn tất. Đây là burst, không phải kết luận sustainable RPS hoặc ngưỡng user tối đa.

## Kết nối, lỗi và bằng chứng

${errors}

${connections}

Client connect callback đo cả scheduling của Node/OS, không phải packet trace hoặc chính xác thời gian connect của Nginx upstream. Tuy vậy, các kết nối trực tiếp mất hơn 2s cho thấy timeout 2s ở đường gateway cần được kiểm chứng trong bài tối ưu riêng. Qua Nginx còn thêm Docker bridge và host.docker.internal.

Nginx hiện dùng proxy_connect_timeout=2s, max_fails=1, fail_timeout=3s. Connect timeout có thể tạm đánh dấu upstream không khả dụng; khi cả hai bị đánh dấu thì có no live upstreams. Không thay đổi cấu hình này trong bài A/B.

## Những gì chưa kết luận

- Chưa tách được Nginx process với Docker bridge/Windows connector backlog; muốn tách tiếp cần kiểm tra một đường triển khai cùng network hoặc bài chỉ thay từng cấu hình.
- Chưa CPU profile BCrypt hoặc tách chi phí MongoDB/OS; CPU 100% là quan sát, không phải attribution tuyệt đối.
- Hai API trên cùng máy chia sẻ CPU; thêm JVM trên cùng máy không đồng nghĩa thêm năng lực CPU.
- Backend hoàn thành 1.000 login trong deadline không có nghĩa 1.000 người đều nhận kết quả nhanh; p95 B trong bảng vẫn là thời gian người dùng phải chờ.
- Không dùng kết quả này thay benchmark Atlas/production; index email vẫn cần tối ưu và đo riêng sau.

## Logs và tính tái lập

- comparison.json: cấu hình, checksum, kết quả bốn lượt, aggregate và cleanup.
- Mỗi thư mục A1/B1/B2/A2 có requests.jsonl (1.000 dòng), report.json, resources.jsonl, monitor.log và nginx.log.
- nginx.conf: snapshot nguyên cấu hình; backend-api-*.log và backend-worker-*.log: log fixture.
- Không lưu password/JWT; chỉ token validation boolean. Đã xóa ${report.fixtureUsersDeleted} account của lượt đo, còn ${report.fixtureUsersRemaining}; không sửa account fixture cũ.
- Tool: tools/login-ab.cjs, tools/monitor-login-burst.ps1. Cần fixture gateway 5001 được mở bằng tools/start-distributed.ps1 -Fixture. Script từ chối runtime không phải local fixture.
- Dataset SHA256: ${report.datasetSha256}.
- Artifact SHA256: ${report.artifactSha256}.

## Hướng tối ưu tiếp theo (chưa thực hiện)

1. Đo riêng sau khi bổ sung index email phù hợp và xác nhận IXSCAN; giữ nguyên bộ A/B làm control.
2. Thử thay đổi timeout/fail policy ở ingress theo từng bước, kiểm chứng cả phục hồi khi API thực sự dừng.
3. Điều tra khả năng nhận kết nối/backlog và đường Docker Desktop/Windows; so sánh với backend/Nginx cùng network khi cần.
4. Profile CPU và thiết kế concurrency/queue xác thực có giới hạn, tách tài nguyên API khác. Nếu cần 1.000 login nhanh hơn nhiều, đo nhu cầu CPU rồi tăng tài nguyên thật.
`;
fs.writeFileSync(path.join(directory, 'REPORT.md'), markdown);
fs.writeFileSync(path.join(root, 'docs/LOGIN_AB_TEST.md'), markdown
    + `\n[Comparison JSON](../${relative}/comparison.json) · [A1 raw requests](../${relative}/A1/requests.jsonl) · [B1 raw requests](../${relative}/B1/requests.jsonl) · [B2 raw requests](../${relative}/B2/requests.jsonl) · [A2 raw requests](../${relative}/A2/requests.jsonl).\n`);
const cvPath = path.join(root, 'docs/MIROIR_CV.md');
let cv = fs.readFileSync(cvPath, 'utf8');
const marker = '## 10. Bổ sung 09/12/2026 — đối chứng login A/B qua Nginx và trực tiếp API';
if (!cv.includes(marker)) {
    cv += `\n\n${marker}

- Xây dựng A/B harness dùng cùng một dataset 1.000 account và kiểm tra checksum dữ liệu, index, JAR, Nginx config, PID giữa các lượt.
- A: 1.000 login qua Nginx; B: 500 login trực tiếp mỗi API; chạy counterbalanced A1 → B1 → B2 → A2, cooldown 20s và deadline client 90s, giữ BCrypt cost 12.
- ${report.runs.map(run => `${run.label}: ${run.successful}/1.000 thành công, p95(success) ${format(run.successLatencyMs.p95 / 1000)}s`).join('; ')}.
- ${conclusion}
- Không áp dụng tối ưu, thêm index hoặc đổi timeout trong bài này. Không ghi đã tối ưu để toàn hệ thống qua Nginx phục vụ thành công 1.000 login, hoặc suy ra ngưỡng production từ fixture local.
- Log từng request không chứa credentials/JWT, OS/JVM resources, upstream logs và token checks được lưu; 1.000 account test đã dọn, còn 0.
- Bằng chứng: [LOGIN_AB_TEST.md](LOGIN_AB_TEST.md), [comparison.json](../${relative}/comparison.json).

Gợi ý câu description, chỉ dùng nếu phù hợp phần việc thực tế:

> Designed counterbalanced 1,000-user authentication A/B tests with identical data and runtime configuration, separating ingress-path failures from backend latency constraints using per-request telemetry, resource monitoring, and upstream logs.
`;
    fs.writeFileSync(cvPath, cv);
}
console.log(JSON.stringify({ report: path.join('docs', 'LOGIN_AB_TEST.md'), aggregate: report.aggregate,
    conclusion: report.conclusion, cleanedUsers: report.fixtureUsersDeleted }, null, 2));
