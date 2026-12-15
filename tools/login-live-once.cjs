// Explicitly invoked one-shot test of the user's existing localhost gateway.
// No database writes, account creation, retries, topology switches or API spawning.
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const assert = require('node:assert/strict');
const { performance } = require('node:perf_hooks');
assert(process.argv.includes('--live-gateway-5003-once'), 'Explicit live invocation required');
const root = path.resolve(__dirname, '..');
const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
assert(!runtime.fixture && runtime.gatewayPort === 5003 && runtime.dockerApi);
assert.deepEqual(runtime.instances.filter(i => i.role === 'api').map(i => i.port).sort(), [5101, 5102]);
const account = JSON.parse(fs.readFileSync(path.join(root, 'work/customer-demo-account.json')));
const body = Buffer.from(JSON.stringify({ email: account.email, password: account.password }));
const directory = path.join(root, 'work/login-live-once', new Date().toISOString().replaceAll(/[:.]/g, '-'));
fs.mkdirSync(directory, { recursive: true });
const report = { status: 'preflight', target: 'http://127.0.0.1:5003/api/user-auth/login',
    requests: 1000, distinctAccounts: 1, database: 'existing Atlas database',
    sameGatewayAsFrontend: true, runtime, retries: 0, deadlineMs: 90000, credentialsSaved: false };
const save = () => {
    fs.writeFileSync(path.join(directory, 'report.json'), JSON.stringify(report, null, 2));
    fs.mkdirSync(path.join(root, 'work/login-live-once'), { recursive: true });
    fs.writeFileSync(path.join(root, 'work/login-live-once/latest.json'), JSON.stringify({ directory, status: report.status }, null, 2));
};
let agent;
(async () => {
    const check = await fetch(report.target, { method: 'POST', headers: { 'Content-Type': 'application/json' },
        body, signal: AbortSignal.timeout(15000) });
    assert.equal(check.status, 200, 'Demo account preflight failed');
    const preflight = await check.json(); assert(preflight.success && preflight.result?.token);
    const expectedId = preflight.result.user.id;
    agent = new http.Agent({ keepAlive: false, maxSockets: 1000, maxTotalSockets: 1000 });
    report.startedAt = new Date().toISOString(); report.status = 'running'; save();
    console.log('START: 1000 logins through the same Nginx 5003 and APIs 5101/5102 as the web. Atlas stays connected.');
    const start = performance.now(), rows = [];
    const progress = setInterval(() => console.log(`Progress: ${rows.length}/1000 complete`), 10000);
    try {
        await Promise.all(Array.from({ length: 1000 }, (_, index) => new Promise(resolve => {
            const began = performance.now();
            const row = { index, dispatchMs: began - start, status: 0, success: false };
            let finished = false;
            const done = error => {
                if (finished) return; finished = true;
                row.ms = performance.now() - began;
                if (error) row.error = error.code || error.name;
                rows.push(row); resolve();
            };
            const request = http.request(report.target, { method: 'POST', agent,
                signal: AbortSignal.timeout(90000), headers: { 'Content-Type': 'application/json', 'Content-Length': body.length } }, response => {
                row.status = response.statusCode; row.instance = response.headers['x-instance-id'] || 'unknown';
                let text = ''; response.setEncoding('utf8');
                response.on('data', chunk => { if (text.length < 200000) text += chunk; });
                response.on('end', () => {
                    try { const result = JSON.parse(text); row.success = row.status === 200 && result.success === true
                        && result.result?.user?.id === expectedId && typeof result.result.token === 'string'; }
                    catch { row.error = 'NON_JSON_RESPONSE'; }
                    done();
                });
                response.on('error', done); response.on('aborted', () => done({ code: 'RESPONSE_ABORTED' }));
            });
            request.on('error', done); request.end(body);
        })));
    } finally { clearInterval(progress); }
    report.finishedAt = new Date().toISOString(); report.wallSeconds = (performance.now() - start) / 1000;
    report.successful = rows.filter(row => row.success).length; report.failed = rows.length - report.successful;
    report.dispatchSpanMs = Math.max(...rows.map(row => row.dispatchMs));
    report.statusCounts = rows.reduce((counts, row) => { counts[row.status] = (counts[row.status] || 0) + 1; return counts; }, {});
    report.errorCounts = rows.reduce((counts, row) => { if (row.error) counts[row.error] = (counts[row.error] || 0) + 1; return counts; }, {});
    fs.writeFileSync(path.join(directory, 'requests.jsonl'), rows.map(row => JSON.stringify(row)).join('\n'));
    report.status = 'completed';
    console.log(`DONE: ${report.successful}/1000 succeeded; gateway 5003 and the existing API containers were kept running.`);
    console.log('Logs:', directory);
})().catch(error => { report.status = 'failed'; report.error = error.message; console.error(error.message); process.exitCode = 1; })
    .finally(() => { agent?.destroy(); save(); });
