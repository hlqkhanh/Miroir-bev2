const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const directory = JSON.parse(fs.readFileSync(path.join(root, 'work/login-repeat/latest.json'))).directory;
const report = JSON.parse(fs.readFileSync(path.join(directory, 'comparison.json')));
assert.equal(report.status, 'completed');
assert.equal(report.repeatOnly, true);
assert.equal(report.runtime.dockerApi, true);
assert.equal(report.fixtureUsersDeleted, 1000);
assert.equal(report.fixtureUsersRemaining, 0);
assert.equal(report.runs.length, 1);
const run = report.runs[0];
const rows = fs.readFileSync(path.join(directory, run.label, 'requests.jsonl'), 'utf8').trim().split('\n').map(JSON.parse);
assert.equal(rows.length, 1000);
assert.equal(new Set(rows.map(row => row.index)).size, 1000);
assert.equal(rows.filter(row => row.success).length, run.successful);
assert.equal(run.issuedTokenVerified, true);
assert(run.healthAfter.every(row => row.status === 200));
const previousDirectory = JSON.parse(fs.readFileSync(path.join(root, 'work/login-network-ab/latest.json'))).directory;
const previous = JSON.parse(fs.readFileSync(path.join(previousDirectory, 'comparison.json')));
assert.equal(report.artifactSha256, previous.artifactSha256);
assert.equal(run.nginxConfigSha256, previous.topologyConfigSha256.docker);
const config = fs.readFileSync(path.join(directory, 'nginx.conf'), 'utf8');
assert(!config.includes('limit_req'));
report.rateLimitImplemented = false;
report.previousComparison = previousDirectory;
fs.writeFileSync(path.join(directory, 'comparison.json'), JSON.stringify(report, null, 2));
const f = value => Number(value).toFixed(2);
const relative = path.relative(root, directory).replaceAll('\\', '/');
const isolatedNote = report.runtime.isolated
    ? 'Lượt này chạy cụm fixture riêng ở gateway 5001, API host 5201/5202; không dừng Atlas gateway 5003. Hai API/worker live vẫn chạy và chia sẻ tài nguyên máy, không có fixture worker. Không coi đây là A/B chỉ đổi một biến so với lần trước. Không bắn tải vào Atlas.'
    : 'Cụm live tạm được chuyển sang fixture trong bài đo và được khôi phục sau đó.';
const text = `# Miroir — chạy lại một burst 1.000 login (09/12/2026)

- Topology: Nginx + hai API cùng Docker network, worker riêng; Mongo fixture local. Chưa triển khai rate limit login/OTP.
- JAR ${report.artifactSha256}; khớp đợt Docker A/B trước. Java 21.0.12.1, heap 64/512 MB, BCrypt cost 12, Nginx connect 5s/max_fails 3/fail_timeout 3s, index giữ nguyên.
- 1.000 tài khoản test riêng, cùng một password/hash ngẫu nhiên (không lưu credentials/JWT); một POST/tài khoản, không client retry/ramp-up, deadline 90s. Đây là HTTP burst, không phải 1.000 browser hoặc bài chạy liên tục.
- 12 warmup tuần tự trước burst, không tính trong số đo; API được khởi động lại trước bài. Lịch sử JIT/cache/OS và cohort không trùng hoàn toàn với đợt trước; không coi là phép đối chứng cùng dataset giữa hai ngày/lượt độc lập.
- ${isolatedNote}

| Chỉ số | Kết quả |
| --- | ---: |
| Thành công | ${run.successful}/1.000 |
| Thất bại | ${run.failed} (${f(run.errorPercent)}%) |
| p50 nhóm thành công | ${f(run.successLatencyMs.p50 / 1000)}s |
| p95 nhóm thành công | ${f(run.successLatencyMs.p95 / 1000)}s |
| Thời gian cả burst | ${f(run.wallSeconds)}s |
| Khoảng dispatch 1.000 request | ${f(run.dispatchSpanMs)}ms |

- HTTP statuses: ${JSON.stringify(run.statusCounts)} (0 = không nhận HTTP response).
- Transport/parse errors: ${JSON.stringify(run.errorCounts)}. NON_JSON_RESPONSE có thể trùng HTTP 502, không cộng đôi số request lỗi.
- Nginx upstream timeout=${run.nginx.upstreamConnectTimeoutEvents}, no-live-upstreams=${run.nginx.noLiveUpstreamEvents}, connection-limit events=${run.nginx.connectionLimitEvents}.
- API instance counts: ${JSON.stringify(run.instanceCounts)}. Token phát hành đã kiểm tra dùng được; health gateway/hai API sau burst đều 200.
- Đợt trước hai lượt Docker qua Nginx đều 959/1.000, p95 lần lượt 27,62s và 28,46s. Kết quả này là một lượt đo lại, không xác định sustainable RPS hay công suất tối đa/production.
- Đã dọn ${report.fixtureUsersDeleted} account test, còn ${report.fixtureUsersRemaining}. Dataset SHA256 ${report.datasetSha256}. Dữ liệu Atlas không được dùng làm đích load.

Logs: [comparison.json](../${relative}/comparison.json), [raw requests](../${relative}/${run.label}/requests.jsonl), [runner.log](../${relative}/runner.log); cùng thư mục có backend logs và monitor/resources/nginx logs trong ${run.label}.

Chạy lại: khởi động fixture bằng tools/start-distributed.ps1 -Fixture -DockerApi, sau đó LOGIN_REPEAT_ONLY=true với LOGIN_NETWORK_COMPARE=false và LOGIN_NGINX_TUNING=false; chạy node tools/login-ab.cjs. Với fixture chạy song song, LOGIN_RUNTIME_FILE trỏ metadata riêng của fixture; compose snapshot và cổng được ghi trong runtime của comparison.json. Tool từ chối live/Atlas runtime.
`;
fs.writeFileSync(path.join(root, 'docs/LOGIN_REPEAT.md'), text);
fs.writeFileSync(path.join(directory, 'REPORT.md'), text.replaceAll(`../${relative}/`, './'));
fs.appendFileSync(path.join(root, 'docs/MIROIR_CV.md'), `\n\nBổ sung lượt chạy lại 1.000 login ngày 09/12/2026 (${report.runId}): ${run.successful}/1.000 thành công, ${run.failed} thất bại, p95(success) ${f(run.successLatencyMs.p95 / 1000)}s, burst ${f(run.wallSeconds)}s; HTTP=${JSON.stringify(run.statusCounts)}, errors=${JSON.stringify(run.errorCounts)}. Giữ nguyên JAR/config Docker, chưa thêm rate limit. Fixture local, không suy thành production capacity. Đã dọn 1.000 account. [Báo cáo](LOGIN_REPEAT.md), [log](../${relative}/comparison.json).\n`);
console.log(JSON.stringify({ directory, successful: run.successful, failed: run.failed,
    statuses: run.statusCounts, errors: run.errorCounts, p95Ms: run.successLatencyMs.p95,
    wallSeconds: run.wallSeconds, nginx: run.nginx }, null, 2));
