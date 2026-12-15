// One burst of distinct customer logins. Never runs against Atlas/live gateway.
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const os = require('node:os');
const assert = require('node:assert/strict');
const { randomBytes, randomUUID } = require('node:crypto');
const { createRequire } = require('node:module');
const { spawn } = require('node:child_process');
const { performance } = require('node:perf_hooks');

const root = path.resolve(__dirname, '..');
const requireBackend = createRequire(path.join(root, '../miroir/backend/package.json'));
const { MongoClient } = requireBackend('mongodb');
const bcrypt = requireBackend('bcryptjs');
const { chromium } = require(path.join(root, '../miroir/work/e2e-runtime/node_modules/@playwright/test'));
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
assert(runtime.fixture && runtime.gatewayPort === 5001, 'Only the local fixture gateway is allowed');
const users = Number(process.env.LOGIN_BURST_USERS || 1000);
assert(Number.isInteger(users) && users > 0 && users <= 10000);
const timeoutMs = 90000; // Same request deadline as the frontend user API.
const runId = new Date().toISOString().replaceAll(/[:.]/g, '-') + '-' + randomUUID().slice(0, 8);
const output = path.join(root, 'work/login-burst', runId);
fs.mkdirSync(output, { recursive: true });
// Login normalizes email to lower case before querying MongoDB.
const prefix = ('login-load-' + runId).toLowerCase();
const password = randomBytes(24).toString('base64url');
const client = new MongoClient(state.uri);
const agent = new http.Agent({ keepAlive: false, maxSockets: users, maxTotalSockets: users });
const records = [];
const probes = [];
let monitor, monitorLog, browser, db, interval, probeInterval, batchStart;
let representativeToken;
const report = {
    runId, status: 'running', users, scenario: 'One HTTP POST per distinct customer, no retries and no ramp-up',
    target: 'http://127.0.0.1:5001/api/user-auth/login', frontend: 'http://127.0.0.1:5174',
    database: state.dbName, fixtureOnly: true, clientTimeoutMs: timeoutMs,
    bcryptCost: 12, credentialModel: 'Distinct users, shared randomly generated test password/hash; no credentials saved',
    logicalCpus: os.cpus().length, hostMemoryGB: os.totalmem() / 1024 ** 3,
    runtime, browserLogin: {}, baseline: [],
};
const quantile = (values, p) => {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const i = (sorted.length - 1) * p;
    return sorted[Math.floor(i)] + (sorted[Math.ceil(i)] - sorted[Math.floor(i)]) * (i % 1);
};
const save = () => fs.writeFileSync(path.join(output, 'report.json'), JSON.stringify(report, null, 2));
async function health(port, timeout = 2000) {
    const start = performance.now();
    try {
        const response = await fetch(`http://127.0.0.1:${port}/api/health`, { signal: AbortSignal.timeout(timeout) });
        return { port, status: response.status, ms: performance.now() - start };
    } catch (error) {
        return { port, status: 0, error: error.name, ms: performance.now() - start };
    }
}
function login(index, measured = true) {
    const start = performance.now();
    const payload = Buffer.from(JSON.stringify({ email: `${prefix}-${index}@load.miroir.test`, password }));
    const row = { index, dispatchMs: measured ? start - batchStart : 0, status: 0, success: false };
    return new Promise(resolve => {
        let finished = false;
        const finish = (error) => {
            if (finished) return;
            finished = true;
            row.ms = performance.now() - start;
            row.completedMs = measured ? performance.now() - batchStart : row.ms;
            if (error) row.error = error.code || error.name;
            if (measured) records.push(row);
            resolve(row);
        };
        const request = http.request('http://127.0.0.1:5001/api/user-auth/login', {
            method: 'POST', agent,
            headers: { 'Content-Type': 'application/json', 'Content-Length': payload.length },
            signal: AbortSignal.timeout(timeoutMs),
        }, response => {
            row.status = response.statusCode;
            row.instance = response.headers['x-instance-id'] || 'unknown';
            row.ttfbMs = performance.now() - start;
            let body = '';
            response.setEncoding('utf8');
            response.on('data', chunk => { if (body.length < 200000) body += chunk; });
            response.on('end', () => {
                try {
                    const json = JSON.parse(body);
                    row.success = row.status === 200 && json.success === true && json.code === 200
                        && typeof json.result?.token === 'string'
                        && json.result.token.split('.').length === 3
                        && json.result.user?.id === `${prefix}-${index}`;
                    if (row.success) representativeToken = json.result.token;
                    else if (typeof json.message === 'string') row.message = json.message;
                } catch { row.error = 'NON_JSON_RESPONSE'; }
                finish();
            });
            response.on('error', finish);
            response.on('aborted', () => finish({ code: 'RESPONSE_ABORTED' }));
        });
        request.on('socket', socket => {
            socket.once('connect', () => { row.connectedMs = performance.now() - batchStart; });
        });
        request.on('error', finish);
        request.end(payload);
    });
}

(async () => {
    await client.connect(); db = client.db(state.dbName);
    const hash = await bcrypt.hash(password, 12);
    const now = new Date();
    const rows = Array.from({ length: users }, (_, index) => ({
        id: `${prefix}-${index}`, email: `${prefix}-${index}@load.miroir.test`,
        name: `Load test customer ${index}`, passwordHash: hash, status: 'active',
        profileCompleted: true, profileSkipped: false, profile: {}, favoriteProductIds: [],
        createdAt: now, updatedAt: now, loadTestRunId: runId,
    }));
    await db.collection('users').insertMany(rows);
    report.fixtureUsersCreated = await db.collection('users').countDocuments({ loadTestRunId: runId });
    assert.equal(report.fixtureUsersCreated, users);
    report.userIndexes = (await db.collection('users').listIndexes().toArray())
        .map(({ name, key, unique }) => ({ name, key, unique: !!unique }));
    save();
    console.log(`Prepared ${users} isolated users with BCrypt cost 12`);

    browser = await chromium.launch({ channel: 'chrome', headless: true });
    const page = await browser.newPage();
    const uiErrors = [];
    page.on('pageerror', error => uiErrors.push(error.message));
    await page.goto('http://127.0.0.1:5174/login');
    await page.locator('input[type=email]:visible').fill(rows[0].email);
    await page.locator('input[type=password]:visible').fill(password);
    const loginResponse = page.waitForResponse(response => response.url().endsWith('/user-auth/login'));
    await page.locator('button[type=submit]:visible').click();
    const uiResponse = await loginResponse;
    if (uiResponse.status() !== 200) {
        const failure = await uiResponse.json();
        report.browserLogin = { success: false, status: uiResponse.status(), message: failure.message };
    }
    assert.equal(uiResponse.status(), 200);
    await page.waitForURL(/\/app/, { timeout: 20000 });
    assert.deepEqual(uiErrors, []);
    report.browserLogin = { success: true, runtimeErrors: uiErrors };
    await browser.close(); browser = null;
    for (let i = 0; i < 5; i++) {
        const result = await login(i % users, false);
        assert(result.success, 'Sequential baseline login failed');
        report.baseline.push({ ms: result.ms, instance: result.instance });
    }
    report.healthBefore = await Promise.all([health(5001), health(5101), health(5102)]);
    assert(report.healthBefore.every(row => row.status === 200));
    monitorLog = fs.openSync(path.join(output, 'monitor.log'), 'w');
    monitor = spawn('pwsh.exe', ['-NoProfile', '-File', path.join(__dirname, 'monitor-login-burst.ps1'),
        '-OutputPath', path.join(output, 'resources.jsonl'), '-StopPath', path.join(output, 'stop-monitor')],
        { cwd: root, windowsHide: true, stdio: ['ignore', monitorLog, monitorLog] });
    await new Promise(resolve => setTimeout(resolve, 2500));
    report.startedAt = new Date().toISOString();
    batchStart = performance.now();
    console.log(`BURST: dispatching ${users} distinct logins; client deadline ${timeoutMs / 1000}s`);
    interval = setInterval(() => console.log(`Progress: ${records.length}/${users} completed, ${records.filter(row => row.success).length} successful`), 10000);
    let probing = false;
    probeInterval = setInterval(async () => {
        if (probing) return;
        probing = true;
        probes.push({ offsetMs: performance.now() - batchStart, ...await health(5001) });
        probing = false;
    }, 3000);
    await Promise.all(Array.from({ length: users }, (_, index) => login(index)));
    report.wallSeconds = (performance.now() - batchStart) / 1000;
    clearInterval(interval); clearInterval(probeInterval);
    const successful = records.filter(row => row.success);
    const durations = successful.map(row => row.ms);
    report.successful = successful.length;
    report.failed = users - successful.length;
    report.allLoginsSuccessful = report.failed === 0;
    report.errorPercent = report.failed / users * 100;
    report.successfulRpsAcrossBurst = successful.length / report.wallSeconds;
    report.dispatchSpanMs = Math.max(...records.map(row => row.dispatchMs));
    report.successLatencyMs = {
        min: durations.length ? Math.min(...durations) : null, p50: quantile(durations, .5),
        p95: quantile(durations, .95), p99: quantile(durations, .99),
        max: durations.length ? Math.max(...durations) : null,
    };
    report.completedWithinSeconds = Object.fromEntries([1, 5, 10, 30, 60, 90].map(seconds =>
        [seconds, successful.filter(row => row.completedMs <= seconds * 1000).length]));
    report.statusCounts = records.reduce((all, row) => { all[row.status] = (all[row.status] || 0) + 1; return all; }, {});
    report.errorCounts = records.filter(row => row.error).reduce((all, row) => { all[row.error] = (all[row.error] || 0) + 1; return all; }, {});
    report.instanceCounts = records.reduce((all, row) => { const key = row.instance || 'unknown'; all[key] = (all[key] || 0) + 1; return all; }, {});
    report.healthDuring = probes;
    report.finishedAt = new Date().toISOString();
    fs.writeFileSync(path.join(output, 'requests.jsonl'), records.map(row => JSON.stringify(row)).join('\n'));
    report.healthAfter = await Promise.all([health(5001, 30000), health(5101, 30000), health(5102, 30000)]);
    if (representativeToken) {
        const me = await fetch('http://127.0.0.1:5001/api/user-auth/me', {
            headers: { Authorization: 'Bearer ' + representativeToken }, signal: AbortSignal.timeout(30000),
        });
        report.issuedTokenVerified = me.status === 200 && (await me.json()).success === true;
    }
    report.status = 'completed';
    console.log(JSON.stringify({ successful: report.successful, failed: report.failed, wallSeconds: report.wallSeconds,
        dispatchSpanMs: report.dispatchSpanMs, p95Ms: report.successLatencyMs.p95, statusCounts: report.statusCounts }, null, 2));
})().catch(error => {
    report.status = 'failed';
    report.harnessError = error.message;
    console.error(error.message);
    process.exitCode = 1;
}).finally(async () => {
    clearInterval(interval); clearInterval(probeInterval);
    if (browser) await browser.close();
    fs.writeFileSync(path.join(output, 'stop-monitor'), 'done');
    if (monitor) await new Promise(resolve => {
        if (monitor.exitCode !== null) return resolve();
        monitor.once('exit', resolve);
        setTimeout(resolve, 5000).unref();
    });
    if (monitorLog !== undefined) fs.closeSync(monitorLog);
    if (db) {
        report.fixtureUsersDeleted = (await db.collection('users').deleteMany({ loadTestRunId: runId })).deletedCount;
        report.fixtureUsersRemaining = await db.collection('users').countDocuments({ loadTestRunId: runId });
    }
    agent.destroy();
    await client.close();
    save();
    fs.writeFileSync(path.join(root, 'work/login-burst/latest.json'), JSON.stringify({ directory: output, status: report.status }, null, 2));
    console.log('Saved login burst report:', path.relative(root, output));
});
