// One fixture-only login burst, with proof the existing Grafana datasource sees it.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const root = path.resolve(__dirname, '..');
const setup = path.join(root, 'work/login-observed-setup');
fs.mkdirSync(setup, { recursive: true });
const read = p => JSON.parse(fs.readFileSync(path.join(root, p)));
const runtime = read('work/distributed-processes.json');
assert(runtime.fixture && runtime.dockerApi && runtime.gatewayPort === 5001);
assert.deepEqual(runtime.instances.filter(i => i.role === 'api').map(i => i.port).sort(), [5101, 5102]);
const previous = read('work/login-repeat/latest.json');
fs.writeFileSync(path.join(setup, 'previous.json'), JSON.stringify(previous, null, 2));
const token = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
async function query(expression) {
    const response = await fetch('http://127.0.0.1:9090/api/v1/query?query=' + encodeURIComponent(expression));
    const body = await response.json(); assert.equal(body.status, 'success'); return body.data.result;
}
async function targets() {
    const body = await (await fetch('http://127.0.0.1:9090/api/v1/targets')).json();
    return body.data.activeTargets.filter(t => t.labels.job === 'miroir-api').map(t => ({
        instance: t.labels.instance, health: t.health, lastScrape: t.lastScrape, lastError: t.lastError,
    }));
}
async function counts() {
    return Promise.all([5101, 5102].map(async port => {
        const response = await fetch(`http://127.0.0.1:${port}/actuator/prometheus`, {
            headers: { Authorization: 'Bearer ' + token }, signal: AbortSignal.timeout(10000),
        });
        assert.equal(response.status, 200);
        const lines = (await response.text()).split('\n').filter(line =>
            line.startsWith('http_server_requests_seconds_count{') && line.includes('uri="/api/user-auth/login"')
            && line.includes('method="POST"'));
        return { port, count: lines.reduce((sum, line) => sum + Number(line.match(/}\s+([\d.eE+-]+)/)[1]), 0) };
    }));
}
const counter = 'sum(http_server_requests_seconds_count{job="miroir-api",method="POST",uri="/api/user-auth/login"})';
const rate = 'sum(rate(http_server_requests_seconds_count{job="miroir-api",method="POST",uri="/api/user-auth/login"}[1m]))';
(async () => {
    const before = { at: new Date().toISOString(), targets: await targets(), counts: await counts() };
    assert.equal(before.targets.length, 2); assert(before.targets.every(t => t.health === 'up'));
    fs.writeFileSync(path.join(setup, 'before.json'), JSON.stringify(before, null, 2));
    console.log('Both monitored APIs UP; starting 1000 logins through Nginx 5001');
    const fd = fs.openSync(path.join(setup, 'runner.log'), 'w');
    const exitCode = await new Promise((resolve, reject) => {
        const child = spawn(process.execPath, ['tools/login-ab.cjs'], { cwd: root, windowsHide: true,
            env: { ...process.env, LOGIN_REPEAT_ONLY: 'true', LOGIN_NETWORK_COMPARE: 'false',
                LOGIN_NGINX_TUNING: 'false', LOGIN_RUNTIME_FILE: 'work/distributed-processes.json' },
            stdio: ['ignore', fd, fd] });
        child.once('error', reject); child.once('exit', resolve);
    });
    fs.closeSync(fd); assert.equal(exitCode, 0);
    const directory = read('work/login-repeat/latest.json').directory;
    assert.notEqual(directory, previous.directory);
    const reportPath = path.join(directory, 'comparison.json');
    const report = JSON.parse(fs.readFileSync(reportPath)); const run = report.runs[0];
    assert.equal(report.status, 'completed');
    const afterCounts = await counts(); const total = afterCounts.reduce((sum, row) => sum + row.count, 0);
    const polls = []; let currentTargets, recorded;
    for (let attempt = 0; attempt < 20; attempt++) {
        currentTargets = await targets(); recorded = await query(counter);
        const count = Number(recorded[0]?.value[1] || 0);
        polls.push({ at: new Date().toISOString(), targets: currentTargets, prometheusLoginCount: count });
        if (count >= total && currentTargets.every(t => t.health === 'up'
            && Date.parse(t.lastScrape) > Date.parse(run.finishedAt))) break;
        if (attempt === 19) throw Error('Final login counts not stored in Prometheus');
        await sleep(5000);
    }
    const endMs = Date.now(), startMs = Date.parse(run.startedAt) - 45000;
    const rangeResponse = await fetch('http://127.0.0.1:9090/api/v1/query_range?' + new URLSearchParams({
        query: rate, start: String(startMs / 1000), end: String(endMs / 1000), step: '5',
    }));
    const range = await rangeResponse.json(); assert.equal(range.status, 'success');
    const peakRps = Math.max(0, ...range.data.result.flatMap(series => series.values.map(v => Number(v[1]))));
    assert(peakRps > 0, 'No login throughput visible in Grafana datasource');
    const url = `http://localhost:3000/d/miroir-api/miroir-api?from=${startMs}&to=${endMs + 15000}&timezone=browser`;
    report.observation = { before, afterCounts, recorded, polls, targets: currentTargets,
        dashboardRateExpression: rate, range, peakSmoothedLoginRps: peakRps, grafanaUrl: url,
        expectedWarmupLogins: 12, successfulBurstLogins: run.successful,
        directLoginCounterDelta: total - before.counts.reduce((sum, row) => sum + row.count, 0),
        previousDirectory: previous.directory };
    fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));
    fs.writeFileSync(path.join(directory, 'observation.json'), JSON.stringify(report.observation, null, 2));
    fs.copyFileSync(path.join(setup, 'runner.log'), path.join(directory, 'runner.log'));
    console.log(JSON.stringify({ directory, successful: run.successful, failed: run.failed,
        p95Ms: run.successLatencyMs.p95, errors: run.errorCounts, nginx: run.nginx,
        prometheusCount: recorded, directLoginCounterDelta: report.observation.directLoginCounterDelta,
        peakSmoothedLoginRps: peakRps, grafanaUrl: url }, null, 2));
})().catch(error => { console.error(error.stack); process.exitCode = 1; });
