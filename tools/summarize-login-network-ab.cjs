const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

const root = path.resolve(__dirname, '..');
const directory = JSON.parse(fs.readFileSync(path.join(root, 'work/login-network-ab/latest.json'))).directory;
const reportPath = path.join(directory, 'comparison.json');
const report = JSON.parse(fs.readFileSync(reportPath));
assert.equal(report.networkCompare, true);
assert.equal(report.status, 'completed');
assert.equal(report.finalTopology, 'docker');
assert.equal(report.fixtureUsersDeleted, 1000);
assert.equal(report.fixtureUsersRemaining, 0);
assert.deepEqual(report.runs.map(run => run.label), [
    'A1-native', 'B1-native', 'B1-docker', 'A1-docker',
    'A2-docker', 'B2-docker', 'B2-native', 'A2-native',
]);

function percentile(values, p) {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const at = (sorted.length - 1) * p;
    return sorted[Math.floor(at)] + (sorted[Math.ceil(at)] - sorted[Math.floor(at)]) * (at % 1);
}
function counts(rows, field) {
    return rows.reduce((result, row) => {
        if (row[field] != null) result[row[field]] = (result[row[field]] || 0) + 1;
        return result;
    }, {});
}
const raw = {};
for (const run of report.runs) {
    const rows = fs.readFileSync(path.join(directory, run.label, 'requests.jsonl'), 'utf8')
        .trim().split('\n').map(JSON.parse);
    assert.equal(rows.length, 1000);
    assert.equal(new Set(rows.map(row => row.index)).size, 1000);
    assert.equal(rows.filter(row => row.success).length, run.successful);
    assert.equal(run.datasetSha256, report.datasetSha256);
    assert.equal(run.runtime.artifactSha256.toLowerCase(), report.artifactSha256);
    assert.equal(run.nginxConfigSha256, report.topologyConfigSha256[run.topology]);
    assert.equal(!!run.runtime.dockerApi, run.topology === 'docker');
    assert.equal(run.issuedTokenVerified, true);
    assert.ok(run.healthAfter.every(row => row.status === 200));
    if (run.mode === 'B') assert.deepEqual(run.targetCounts, { 5101: 500, 5102: 500 });
    const gatewayLog = fs.readFileSync(path.join(directory, run.label, 'nginx.log'), 'utf8');
    run.nginxLoginAccessCounts = [...gatewayLog.matchAll(/"POST \/api\/user-auth\/login HTTP\/1\.1" (\d{3})/g)]
        .reduce((result, match) => { result[match[1]] = (result[match[1]] || 0) + 1; return result; }, {});
    raw[run.label] = rows;
}
report.aggregate = {};
for (const topology of ['native', 'docker']) {
    for (const mode of ['A', 'B']) {
        const rows = report.runs.filter(run => run.topology === topology && run.mode === mode)
            .flatMap(run => raw[run.label]);
        const success = rows.filter(row => row.success);
        report.aggregate[`${topology}/${mode}`] = {
            requests: rows.length, successful: success.length, failed: rows.length - success.length,
            successPercent: success.length / rows.length * 100,
            successP95Ms: percentile(success.map(row => row.ms), .95),
            statusCounts: counts(rows, 'status'), errorCounts: counts(rows, 'error'),
        };
    }
}
const a = report.aggregate['native/A'];
const da = report.aggregate['docker/A'];
report.successDeltaPercentagePoints = da.successPercent - a.successPercent;
report.limitations = [
    'Native Windows JVMs versus Linux containers: topology, operating system and Docker VM scheduling change together; this does not isolate the Nginx binary.',
    'Same Java 21.0.12.1 build family, application JAR, heap, BCrypt cost and dataset; container APIs have 1 GiB memory limit each, no explicit CPU quota. Docker VM has 12 vCPU / approximately 7.65 GiB shared memory.',
    'Native control B uses Windows localhost. Docker control B still traverses published Docker ports, while Docker A reaches API service names on the internal bridge.',
    'The Windows load generator still reaches Nginx through a published Docker Desktop port; moving upstreams onto the bridge does not remove the client-to-gateway host/VM boundary.',
    'Fixture URI host changes from 127.0.0.1 to host.docker.internal, directConnection=true and database remain identical. docker-fixture profile is used for API fixture transport; login code does not branch on it. Native worker retains test profile. No provider calls in load cases.',
    'Health probes only before/after measured bursts; Docker daemon healthcheck remains enabled in both topologies. Cold-start/JIT, OS scheduling, generator and monitoring overhead remain sources of variation.',
    'No Atlas burst, sustained-RPS test, production sizing or Java application change. Two successful bursts do not establish maximum capacity.',
    'B2-native includes one client-side EADDRINUSE attempt (no HTTP response), recorded as a failed attempt rather than a backend HTTP failure; local generator/socket resource limits affect this experiment.',
];
fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));
const f = value => Number(value).toFixed(2);
const relative = path.relative(root, directory).replaceAll('\\', '/');
const conclusion = `Qua Nginx: native ${a.successful}/2.000 (${f(a.successPercent)}%), Docker cùng network ${da.successful}/2.000 (${f(da.successPercent)}%); chênh lệch ${f(report.successDeltaPercentagePoints)} điểm phần trăm. Direct control: native ${report.aggregate['native/B'].successful}/2.000, Docker ${report.aggregate['docker/B'].successful}/2.000. p95 thành công qua Nginx/Docker ${f(da.successP95Ms / 1000)}s. Đây là kết quả burst trên fixture development, chưa phải giới hạn production.`;
const perRun = report.runs.map(run => `| ${run.label} | ${run.successful}/1.000 | ${run.failed} | ${f(run.successLatencyMs.p95 / 1000)} | ${f(run.wallSeconds)} | ${f(run.dispatchSpanMs)} |`).join('\n');
const aggregate = Object.entries(report.aggregate).map(([key, value]) => `| ${key} | ${value.successful}/${value.requests} | ${f(value.successPercent)}% | ${f(value.successP95Ms / 1000)} | ${JSON.stringify(value.statusCounts)} |`).join('\n');
const errors = report.runs.map(run => `- ${run.label}: status=${JSON.stringify(run.statusCounts)}, errors=${JSON.stringify(run.errorCounts)}; upstream-timeout events=${run.nginx.upstreamConnectTimeoutEvents}, no-live-upstreams=${run.nginx.noLiveUpstreamEvents}, connection-limit=${run.nginx.connectionLimitEvents}, recovery=${f(run.recoveryDelayMs)}ms; gateway login access-log statuses=${JSON.stringify(run.nginxLoginAccessCounts)}.`).join('\n');
const markdown = `# Miroir — Nginx và hai API cùng Docker network (09/12/2026)

## Kết quả

${conclusion}

| Topology / đường gọi | Thành công | Tỷ lệ thành công | p95 thành công (s) | HTTP status (0 = transport error) |
| --- | ---: | ---: | ---: | --- |
${aggregate}

| Lượt | Thành công | Thất bại | p95 thành công (s) | Burst (s) | Dispatch span (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
${perRun}

p95 chỉ tính nhóm thành công; không so p95 của nhóm bị loại nhiều với nhóm hoàn tất đủ như hai workload tương đương. Aggregate percentile được tính lại từ raw requests. Một HTTP 502 cũng có thể có NON_JSON_RESPONSE, không cộng hai mục thành hai request lỗi.

## Kiến trúc mới

Frontend 5175 → gateway 5003 → api-1:5101 / api-2:5102 trong cùng Compose bridge. Gateway không dùng host.docker.internal để gọi API nữa. Hai API vẫn publish localhost 5101/5102 cho Prometheus và direct control. MongoDB Atlas, Redis 6380 dùng chung; native worker 5103 riêng, không thuộc upstream. Chat/Socket.IO tiếp tục tắt.

- Compose overlay: deploy/distributed/compose.docker-api.yml; Nginx: deploy/distributed/nginx.docker-api.conf.
- Java Temurin 21.0.12.1+1, khớp bản native; image pin bằng digest. Cùng JAR ${report.artifactSha256}, -Xms64m/-Xmx512m, BCrypt cost 12; không bật virtual threads, thêm index hay đổi nghiệp vụ.
- Giữ connect timeout 5s, max_fails=3, fail_timeout=3s, read/send timeout 300s và upstream tries 2; khác Nginx config chỉ ở địa chỉ upstream.
- Launcher: tools/start-distributed.ps1 -DockerApi (thêm -Fixture cho DB local). tools/stop-distributed.ps1 tự đọc topology. Secrets API nằm trong env_file thuộc work/ đã gitignore, không đưa vào report hoặc image; khi khởi động lại launcher nạp backend/.env.

## Phương pháp

- Một cohort 1.000 account/email/hash, dùng lại đúng cùng document cho cả 8 lượt; checksum dataset/index kiểm tra trước/sau, JAR hash giữ nguyên. Dataset bài trước đã dọn nên tạo cohort mới và chạy lại native control.
- A=1.000 POST qua gateway fixture 5001. B=500 POST trực tiếp mỗi API, xen kẽ trong cùng dispatch loop; một request/account/case, không retry/ramp-up, deadline 90s.
- Thứ tự: ${report.order.join(' → ')}. Native control nằm trước và sau block Docker; trong mỗi topology có hai A và hai B. Chuyển topology restart process/JIT nhưng giữ DB/cohort/index; metadata PID/container được lưu riêng mỗi case.
- 12 warmup tuần tự trước mỗi case, cooldown 20s. Máy development chung generator/backend/Docker/Mongo fixture; không chạy tải trên Atlas. Thời gian burst không tính startup/warmup/cooldown.
- Dataset SHA256 ${report.datasetSha256}; index SHA256 ${report.indexDefinitionsSha256}. Không có email index như control cũ.

## Lỗi và phục hồi

${errors}

ECONNRESET là lỗi transport không nhận được HTTP response; chưa xác định chính xác thành phần gửi reset bằng packet trace. Nếu không còn upstream connect timeout/502 nhưng vẫn còn reset, phải ghi là cải thiện đường upstream, chưa đạt 1.000/1.000 thành công qua gateway. Không retry để che lỗi. Các lượt trực tiếp và qua Nginx đều có p95 cao thì vẫn còn bài toán thời gian xử lý xác thực.

B2-native có một lỗi EADDRINUSE phát sinh ở socket của load generator; 999 login có HTTP 200, một attempt không có HTTP response. Không gọi đây là một HTTP/backend failure. Giữ nguyên attempt trong mẫu số, không chạy bù để loại bỏ lỗi. Với cooldown 20s, tài nguyên socket/TIME_WAIT và các tiến trình chung máy vẫn là giới hạn của bài development này.

Mỗi case kiểm tra token phát hành dùng được và health gateway/hai API phục hồi 200. Đã dọn ${report.fixtureUsersDeleted} account test, còn ${report.fixtureUsersRemaining}.

## Giới hạn diễn giải

${report.limitations.map(value => '- ' + value).join('\n')}

CPU host Windows từ Get-CimInstance và docker stats của VM/container có phạm vi/cách tính khác nhau; không so trực tiếp phần trăm như cùng một phép đo. resources.jsonl giữ raw samples, Docker API không có PID Windows nên không có Windows JVM working-set/thread samples. Chưa dùng benchmark này để khẳng định OS nào nhanh hơn hay Nginx tự tăng CPU xử lý login.

## Bằng chứng và chạy lại

- [comparison.json](../${relative}/comparison.json), [runner.log](../${relative}/runner.log), [results.csv](../${relative}/results.csv).
- Mỗi case có requests.jsonl 1.000 dòng, report.json, resources.jsonl, monitor.log, nginx.log. Không lưu mật khẩu hoặc JWT. Logs startup/stop và logs API/worker theo từng lần đổi topology cũng nằm trong run directory.
- tools/login-ab.cjs: LOGIN_NETWORK_COMPARE=true, LOGIN_NGINX_TUNING=false; bắt đầu bằng native fixture (tools/start-distributed.ps1 -Fixture). Cuối bài tự giữ Docker topology. Analyzer: tools/summarize-login-network-ab.cjs.
- Preflight đầu bị guard chặn do launcher chưa ghi xong native metadata; chưa tạo account/chưa gửi burst, log tại work/login-network-setup/preflight-guard.log. Không tính vào kết quả.
- Kiểm tra live sau khi phục hồi Atlas được lưu riêng, không cộng vào 8.000 login đo tải.
`;
fs.writeFileSync(path.join(directory, 'REPORT.md'), markdown.replaceAll(`../${relative}/`, './'));
fs.writeFileSync(path.join(root, 'docs/LOGIN_DOCKER_NETWORK_AB.md'), markdown);
fs.writeFileSync(path.join(directory, 'results.csv'), [
    'case,topology,mode,success,failed,p95_success_ms,burst_seconds,status_counts,error_counts',
    ...report.runs.map(run => [run.label, run.topology, run.mode, run.successful, run.failed,
        run.successLatencyMs.p95, run.wallSeconds, JSON.stringify(run.statusCounts), JSON.stringify(run.errorCounts)]
        .map(value => `"${String(value).replaceAll('"', '""')}"`).join(',')),
].join('\n'));
const cvPath = path.join(root, 'docs/MIROIR_CV.md');
const marker = '## 12. Bổ sung 09/12/2026 — hai API và Nginx cùng Docker network';
const previous = fs.readFileSync(cvPath, 'utf8').split(`\n\n${marker}`)[0];
fs.writeFileSync(cvPath, `${previous}\n\n${marker}

- Container hóa hai API bằng image Java 21.0.12.1 pin digest, dùng nguyên JAR/heap, chuyển upstream Nginx sang service DNS trên cùng Compose bridge; worker chạy riêng, chat vẫn tắt, không đổi API/schema/index.
- Thêm launcher/stop hỗ trợ topology Docker API, tách secrets khỏi image/log; giữ cổng gateway 5003 và cổng metrics/direct API 5101/5102.
- Đo 8 burst 1.000 login cùng cohort/checksum, đối chứng qua gateway với 500 request trực tiếp mỗi API; giữ BCrypt cost 12 và Nginx 5s/max_fails 3, ghi raw request, tài nguyên, upstream errors và recovery; dọn sạch 1.000 account fixture.
- ${conclusion}
- [Báo cáo](LOGIN_DOCKER_NETWORK_AB.md), [log và comparison](../${relative}/comparison.json). Native Windows so với Linux Docker thay cả OS/network; không suy kết quả thành production capacity hoặc riêng hiệu ứng Nginx.

> Containerized two Spring Boot API instances behind Nginx on a shared Docker network and evaluated ingress behavior through matched 1,000-login A/B bursts, preserving application artifacts, authentication settings, and dataset checksums.
`);
console.log(JSON.stringify({ directory, aggregate: report.aggregate, delta: report.successDeltaPercentagePoints }, null, 2));
