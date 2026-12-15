// Same-artifact A/B test against the explicitly authorized localhost/Atlas runtime.
// Only catalog GETs are generated. Product detail intentionally records views.
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const assert = require('node:assert/strict');
const { spawn, execFile } = require('node:child_process');
const { promisify } = require('node:util');
const exec = promisify(execFile);
const root = path.resolve(__dirname, '../..');
const base = 'http://127.0.0.1:5003';
const flags = Object.fromEntries(process.argv.slice(2).map(arg => arg.replace(/^--/, '').split('=')));
const cachedOnly = Object.hasOwn(flags, 'cached-only');
const concurrency = (flags.concurrency || '400,800,1000').split(',').map(Number);
const stageSeconds = Number(flags.duration || 120);
assert(concurrency.every((n, i) => Number.isSafeInteger(n) && n > 0 && (!i || n > concurrency[i - 1])));
assert(Number.isInteger(stageSeconds) && stageSeconds >= 5 && stageSeconds <= 600);
const runId = new Date().toISOString().replace(/[:.]/g, '-');
const outputRoot = path.join(root, 'work', cachedOnly ? 'cache-load-high-concurrency' : 'cache-load-comparison');
const output = path.join(outputRoot, runId);
fs.mkdirSync(output, { recursive: true });
const token = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const initial = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
const executable = path.join(root, '.tools/k6/k6-v2.4.0-windows-amd64/k6.exe');
const historical = path.join(root, 'work/k6-catalog/2026-12-06T04-41-17-850Z');
const fixture = JSON.parse(fs.readFileSync(path.join(historical, 'fixture.json')));
const stages = cachedOnly ? [
    { label: 'warmup', vus: 1, seconds: 15 },
    ...concurrency.map(vus => ({ label: 'vus-' + vus, vus, seconds: stageSeconds })),
] : [
    { label: 'warmup', vus: 1, seconds: 15 },
    { label: 'vus-10', vus: 10, seconds: 60 },
    { label: 'vus-50', vus: 50, seconds: 60 },
    { label: 'vus-200', vus: 200, seconds: 120 },
    { label: 'detail-5rps', rate: 5, seconds: 60 },
];
const report = {
    runId, startedAt: new Date().toISOString(), artifactSha256: initial.artifactSha256,
    base, historicalDirectory: historical, stages, logicalCpus: os.cpus().length,
    memoryGB: os.totalmem() / 1024 ** 3, runs: [],
    scope: cachedOnly
        ? 'Cache stays enabled, existing JVM is retained; fixed repeated catalog keys. No detail workload or mutations. Not cold-key or absolute production capacity.'
        : 'Repeated fixed catalog keys; same JAR/config/URLs and heap, cache off then on. Detail adds real product_view events. Not cold-key capacity or maximum production throughput.',
    mode: cachedOnly ? 'cached-only' : 'cache-ab',
};
const save = (file, data) => fs.writeFileSync(file, JSON.stringify(data, null, 2));
const persist = () => save(path.join(output, 'comparison.json'), report);
save(path.join(outputRoot, 'latest.json'), { directory: output });
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
let child;
let cancelled = false;
process.on('SIGINT', () => { cancelled = true; child?.kill(); });
process.on('SIGTERM', () => { cancelled = true; child?.kill(); });

async function api(route) {
    const response = await fetch(base + route, { signal: AbortSignal.timeout(20000) });
    assert.equal(response.status, 200, route);
    const body = await response.json();
    assert(body.success && body.code === 200);
    return body;
}

async function restart(enabled) {
    const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
    assert.equal(runtime.artifactSha256, initial.artifactSha256, 'Do not change the tested JAR');
    const command = `$p=Get-CimInstance Win32_Process -Filter 'ProcessId=${runtime.pid}'; if($p) { if($p.Name -ne 'java.exe' -or $p.CommandLine -notmatch 'work[/\\]live-runtime[/\\]miroir.jar'){throw 'Unexpected Java process'}; Stop-Process -Id ${runtime.pid}; Start-Sleep -Seconds 2 }; ./tools/start-live-check.ps1 ${enabled ? '-EnableCatalogCache' : '-DisableCatalogCache'}`;
    const launchLog = fs.openSync(path.join(output, enabled ? 'start-cache-on.log' : 'start-cache-off.log'), 'a');
    // File handles avoid a Windows descendant keeping execFile's output pipe open.
    const launcher = spawn('pwsh.exe', ['-NoProfile', '-Command', command], {
        cwd: root, windowsHide: true, stdio: ['ignore', launchLog, launchLog],
    });
    launcher.on('error', error => console.error('Launcher:', error.message));
    fs.closeSync(launchLog);
    let current;
    for (let attempt = 0; attempt < 100; attempt++) {
        await sleep(1000);
        current = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
        if (current.pid !== runtime.pid && current.catalogCacheEnabled === enabled) {
            try { await api('/api/health'); break; } catch (_) { }
        }
        if (launcher.exitCode !== null && launcher.exitCode !== 0) throw new Error('Launcher failed; inspect start log');
    }
    assert.notEqual(current.pid, runtime.pid, 'Backend restart timed out');
    assert.equal(current.catalogCacheEnabled, enabled);
    assert.equal(current.artifactSha256, initial.artifactSha256);
    await api('/api/health');
    console.log('READY', enabled ? 'cache-on' : 'cache-off', 'PID', current.pid);
    return current;
}

async function snapshot() {
    const response = await fetch(base + '/actuator/prometheus', {
        headers: { Authorization: 'Bearer ' + token }, signal: AbortSignal.timeout(15000),
    });
    assert.equal(response.status, 200);
    const lines = (await response.text()).split('\n');
    const sum = (name, ...tags) => lines.filter(line => line.startsWith(name + '{') && tags.every(tag => line.includes(tag)))
        .reduce((n, line) => n + Number(line.slice(line.indexOf('}') + 1).trim()), 0);
    return {
        at: Date.now(), mongoCommands: sum('mongodb_driver_commands_seconds_count'),
        productFinds: sum('mongodb_driver_commands_seconds_count', 'command="find"', 'collection="products"'),
        mongoFailures: sum('mongodb_driver_commands_seconds_count', 'status="FAILED"'),
        viewInserts: sum('mongodb_driver_commands_seconds_count', 'command="insert"', 'collection="shop_events"'),
        hits: sum('miroir_catalog_cache_requests_total', 'result="hit"'),
        misses: sum('miroir_catalog_cache_requests_total', 'result="miss"'),
        coalesced: sum('miroir_catalog_cache_requests_total', 'result="coalesced"'),
        redisErrors: sum('miroir_catalog_cache_requests_total', 'result="redis_error"'),
        detailHits: sum('miroir_catalog_product_cache_requests_total', 'result="hit"'),
        javaCpu: sum('process_cpu_usage'), heapBytes: sum('jvm_memory_used_bytes', 'area="heap"'),
        poolInUse: sum('mongodb_driver_pool_checkedout'), poolWaiting: sum('mongodb_driver_pool_waitqueuesize'),
    };
}

async function host(javaPid, k6Pid) {
    const command = `$rows=@(); foreach($taskPid in @(${javaPid},${k6Pid})) { $p=Get-Process -Id $taskPid -ErrorAction SilentlyContinue; if($p){$rows+=@{pid=$p.Id;cpuSeconds=$p.TotalProcessorTime.TotalSeconds;workingSetMB=$p.WorkingSet64/1MB}} }; @{at=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds();freeMemoryMB=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1024;processes=$rows} | ConvertTo-Json -Depth 4 -Compress`;
    try {
        const result = await exec('powershell.exe', ['-NoProfile', '-Command', command], { windowsHide: true, timeout: 5000 });
        return JSON.parse(result.stdout);
    } catch (error) { return { unavailable: error.message, at: Date.now() }; }
}

async function stage(mode, runtime, specification, fixtureFile) {
    if (cancelled) throw new Error('Cancelled');
    const directory = path.join(output, mode, specification.label);
    fs.mkdirSync(directory, { recursive: true });
    const before = await snapshot();
    const samples = [];
    const log = fs.openSync(path.join(directory, 'k6.log'), 'w');
    console.log('START', mode, specification.label, specification.seconds + 's');
    const start = Date.now();
    child = spawn(executable, ['run', '--no-usage-report', '--address', '127.0.0.1:0',
        path.join(__dirname, 'cache-comparison.k6.js')], {
        cwd: root, windowsHide: true, stdio: ['ignore', log, log],
        env: { ...process.env, CATALOG_FIXTURE: fixtureFile, DURATION_SECONDS: String(specification.seconds),
            CONCURRENCY: String(specification.vus || 1), TARGET_RPS: String(specification.rate || 0),
            SUMMARY_PATH: path.join(directory, 'summary.json') },
    });
    const processHandle = child;
    let pending;
    const poll = async () => {
        const [metrics, resources] = await Promise.allSettled([snapshot(), host(runtime.pid, processHandle.pid)]);
        samples.push({ at: Date.now(), metrics: metrics.status === 'fulfilled' ? metrics.value : { unavailable: metrics.reason.message },
            host: resources.status === 'fulfilled' ? resources.value : { unavailable: resources.reason.message } });
    };
    const timer = setInterval(() => { if (!pending) pending = poll().finally(() => { pending = null; }); }, 10000);
    let code;
    try {
        code = await new Promise((resolve, reject) => { processHandle.once('error', reject); processHandle.once('exit', resolve); });
    } finally {
        clearInterval(timer);
        if (pending) await pending;
        child = null;
        fs.closeSync(log);
    }
    const wallSeconds = (Date.now() - start) / 1000;
    const after = await snapshot();
    save(path.join(directory, 'resources.json'), { before, after, samples });
    assert([0, 99].includes(code), 'k6 generator failed; inspect ' + directory);
    const summary = JSON.parse(fs.readFileSync(path.join(directory, 'summary.json')));
    const metric = name => summary.metrics[name]?.values || {};
    const delta = Object.fromEntries(['mongoCommands', 'productFinds', 'mongoFailures', 'viewInserts', 'hits', 'misses', 'coalesced', 'redisErrors', 'detailHits']
        .map(name => [name, after[name] - before[name]]));
    const result = { mode, ...specification, start, end: Date.now(), wallSeconds, exitCode: code,
        started: metric('catalog_started').count || 0, completed: metric('catalog_completed').count || 0,
        successful: metric('catalog_successful').count || 0,
        completedInWindow: metric('catalog_completed_in_window').count || 0,
        successfulRps: (metric('catalog_successful_in_window').count || 0) / specification.seconds,
        p50Ms: metric('catalog_latency').med, p95Ms: metric('catalog_latency')['p(95)'],
        p99Ms: metric('catalog_latency')['p(99)'], errorRate: metric('catalog_errors').rate,
        dropped: metric('dropped_iterations').count || 0, delta,
        perCase: Object.fromEntries(Object.entries(summary.metrics).filter(([key]) => key.startsWith('catalog_case_latency{'))
            .map(([key, value]) => [key, value.values])),
        minimumFreeMemoryMB: Math.min(...samples.map(row => row.host.freeMemoryMB).filter(Number.isFinite)),
    };
    result.unfinished = result.started - result.completed;
    result.mongoCommandsPerSuccess = delta.mongoCommands / Math.max(result.successful, 1);
    report.runs.push(result);
    persist();
    console.log('END', mode, specification.label, 'RPS', result.successfulRps.toFixed(2),
        'p95', result.p95Ms.toFixed(2), 'ms; errors', (result.errorRate * 100).toFixed(2) + '%', 'Mongo', delta.mongoCommands);
}

async function verifyAfterLoad() {
    const validations = [
        ['tools/verify-live-frontend.cjs', 'post-frontend.log', 'work/monitoring-cutover-live-frontend/results.json', 'post-frontend.json'],
        ['tools/verify-monitoring.cjs', 'post-monitoring.log', 'work/monitoring-validation.json', 'post-monitoring.json'],
    ];
    const results = await Promise.allSettled(validations.map(async ([script, logFile, source, destination]) => {
        const result = await exec(process.execPath, [script], { cwd: root, windowsHide: true, timeout: 120000, maxBuffer: 100000 });
        fs.writeFileSync(path.join(output, logFile), result.stdout + result.stderr);
        fs.copyFileSync(path.join(root, source), path.join(output, destination));
    }));
    for (const result of results) if (result.status === 'rejected') throw result.reason;
    const cases = [];
    for (const item of fixture.cases) {
        const response = await fetch(base + item.path, { signal: AbortSignal.timeout(15000) });
        assert.equal(response.status, 200);
        const text = await response.text();
        const body = JSON.parse(text);
        assert(body.success && body.code === 200);
        cases.push({ case: item.name, returnedItems: item.kind === 'shop' ? 1 : body.result[item.kind].length,
            responseBytes: Buffer.byteLength(text), pagination: body.result.pagination });
    }
    save(path.join(output, 'workload-validation.json'), { at: new Date().toISOString(),
        scope: 'Read-only response samples after all load phases; not per-request samples', cases });
    report.postValidation = 'passed';
}

(async () => {
    await api('/api/health');
    for (const item of fixture.cases) {
        const body = await api(item.path);
        assert(item.kind === 'shop' ? body.result.id === item.expectedId : Array.isArray(body.result[item.kind]));
    }
    save(path.join(output, 'fixture.json'), fixture);
    const listing = await api('/api/catalog/products?page=1&limit=12');
    const productId = listing.result.products[0].id;
    const detailFixture = { cases: [{ name: 'hot-detail', weight: 100, kind: 'product', expectedId: productId,
        path: '/api/catalog/products/' + encodeURIComponent(productId), metricName: 'GET /api/catalog/products/{productId}' }] };
    save(path.join(output, 'detail-fixture.json'), detailFixture);
    const version = await exec(executable, ['version'], { windowsHide: true });
    report.k6 = version.stdout.trim();
    persist();
    for (const enabled of cachedOnly ? [true] : [false, true]) {
        const mode = enabled ? 'cache-on' : 'cache-off';
        if (cachedOnly) assert.equal(initial.catalogCacheEnabled, true, 'Start with cache enabled');
        const runtime = cachedOnly ? initial : await restart(enabled);
        for (const specification of stages) {
            await stage(mode, runtime, specification,
                path.join(output, specification.rate ? 'detail-fixture.json' : 'fixture.json'));
        }
    }
    report.status = 'completed';
})().catch(error => {
    report.status = cancelled ? 'cancelled' : 'failed';
    report.error = error.stack;
    console.error(error.stack);
    process.exitCode = 1;
}).finally(async () => {
    try {
        const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
        if (!runtime.catalogCacheEnabled) await restart(true);
        await api('/api/health');
        report.finalRuntime = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
        report.restoredCacheEnabled = true;
    } catch (error) {
        report.restoreError = error.message;
        process.exitCode = 1;
    }
    if (report.status === 'completed' && report.restoredCacheEnabled) {
        try { await verifyAfterLoad(); } catch (error) {
            report.status = 'failed-post-validation';
            report.postValidationError = error.message;
            process.exitCode = 1;
        }
    }
    report.finishedAt = new Date().toISOString();
    persist();
    console.log('REPORT', path.join(output, 'comparison.json'));
});
