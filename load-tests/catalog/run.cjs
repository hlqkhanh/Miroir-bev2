const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const assert = require('node:assert/strict');
const { spawn, execFile } = require('node:child_process');
const { promisify } = require('node:util');
const net = require('node:net');
const { analyze } = require('./results.cjs');
const execFileAsync = promisify(execFile);

const root = path.resolve(__dirname, '../..');
const base = 'http://127.0.0.1:5003';
const flags = Object.fromEntries(process.argv.slice(2).map(arg => arg.replace(/^--/, '').split('=')));
const smoke = Object.hasOwn(flags, 'smoke');
const breakpoint = flags.mode === 'breakpoint';
const saturation = flags.mode === 'saturation' || breakpoint;
assert(!flags.mode || ['slo', 'saturation', 'breakpoint'].includes(flags.mode), 'Unknown test mode');
const rates = smoke ? [1] : breakpoint ? (flags.concurrency || '5,10,25,50,100,200,400,800').split(',').map(Number)
    : (flags.rates || (saturation
    ? '10,15,20,30,40,60,80,100' : '1,2,5,10,15,20,30,40,60,80,100')).split(',').map(Number);
const duration = smoke ? 15 : Number(flags.duration || 60);
const confirmationSeconds = smoke ? 0 : Number(flags.confirm || 120);
const p95Limit = Number(flags['p95-ms'] || 1000);
assert(rates.length > 0 && rates.every((n, i) => n > 0 && Number.isFinite(n)
    && (breakpoint ? Number.isSafeInteger(n) : n <= 100) && (!i || n > rates[i - 1])));
assert(Number.isInteger(duration) && duration >= 5 && duration <= 600);
assert(Number.isInteger(confirmationSeconds) && confirmationSeconds >= 0 && confirmationSeconds <= 600);
assert(p95Limit >= 100 && p95Limit <= 5000);
const executable = path.join(root, '.tools/k6/k6-v2.4.0-windows-amd64/k6.exe');
assert(fs.existsSync(executable), 'Run ./load-tests/install-k6.ps1 first.');
const runId = new Date().toISOString().replace(/[:.]/g, '-');
const output = path.join(root, 'work/k6-catalog', runId + (smoke ? '-smoke' : ''));
fs.mkdirSync(output, { recursive: true });
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const write = (name, value) => fs.writeFileSync(path.join(output, name), JSON.stringify(value, null, 2));
let activeChild;
let activeApiPort;
let cancelled = false;
process.on('SIGINT', () => { cancelled = true; stopK6().catch(() => {}); });
process.on('SIGTERM', () => { cancelled = true; stopK6().catch(() => {}); });

async function json(url, timeout = 5000) {
    const response = await fetch(url, { signal: AbortSignal.timeout(timeout) });
    if (!response.ok) throw Error(`HTTP ${response.status}: ${new URL(url).pathname}`);
    return response.json();
}

async function stopK6() {
    if (!activeChild || activeChild.exitCode !== null) return;
    try {
        await fetch(`http://127.0.0.1:${activeApiPort}/v1/status`, {
            method: 'PATCH', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ data: { type: 'status', id: 'default', attributes: { stopped: true } } }),
            signal: AbortSignal.timeout(2000),
        });
    } catch (_) {
        // Fallback stops only the k6 child created by this runner, never the application.
        activeChild.kill();
    }
}

async function prepareFixture() {
    const browse = await json(base + '/api/catalog/products?page=1&limit=12');
    assert(browse.success && browse.code === 200 && browse.result.products.length);
    const sample = browse.result.products[0];
    const category = encodeURIComponent(sample.category || 'Top');
    const term = encodeURIComponent((sample.category || 'Top').replace(/[^\p{L}\p{N} ]/gu, '').slice(0, 30));
    const cases = [
        { name: 'browse', weight: 40, path: '/api/catalog/products?page=1&limit=12', kind: 'products' },
        { name: 'search', weight: 20, path: `/api/catalog/products?page=1&limit=12&search=${term}`, kind: 'products' },
        { name: 'filter', weight: 15, path: `/api/catalog/products?page=1&limit=12&category=${category}&minPrice=0&maxPrice=10000000`, kind: 'products' },
        { name: 'page2', weight: 10, path: '/api/catalog/products?page=2&limit=12', kind: 'products' },
        { name: 'shop', weight: 10, path: '/api/catalog/shops/' + encodeURIComponent(sample.shopId), kind: 'shop', expectedId: sample.shopId },
        { name: 'outfits', weight: 5, path: '/api/catalog/outfits?page=1&limit=12', kind: 'outfits' },
    ];
    for (const item of cases) {
        item.metricName = item.kind === 'shop' ? 'GET /api/catalog/shops/{shopId}'
            : 'GET /api/catalog/' + item.kind + ' [' + item.name + ']';
        const start = Date.now();
        const response = await json(base + item.path, 15000);
        assert(response.success && response.code === 200, item.name + ' preflight');
        assert(item.kind === 'shop' ? response.result.id === item.expectedId
            : Array.isArray(response.result[item.kind]), item.name + ' contract');
        item.preflightMs = Date.now() - start;
    }
    const fixture = { cases, excluded: 'GET product detail writes product_view; checkout, feedback and providers excluded.' };
    write('fixture.json', fixture);
    return fixture;
}

async function collectResources(k6Pid, javaPid) {
    if (process.platform !== 'win32') return null;
    const command = `$rows=@(); foreach($taskPid in @(${k6Pid},${javaPid})) { $p=Get-Process -Id $taskPid -ErrorAction SilentlyContinue; if($p) { $rows+=@{pid=$p.Id;cpuSeconds=$p.TotalProcessorTime.TotalSeconds;workingSetMB=$p.WorkingSet64/1MB;privateMB=$p.PrivateMemorySize64/1MB} } }; @{at=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds();freeMemoryMB=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1024;processes=$rows} | ConvertTo-Json -Depth 4 -Compress`;
    try {
        const result = await execFileAsync('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', command], {
            windowsHide: true, timeout: 4500, maxBuffer: 20000,
        });
        return JSON.parse(result.stdout);
    } catch (_) { return null; }
}

const selector = 'job="miroir-api",instance="host.docker.internal:5003"';
const observabilityQueries = {
    up: `up{${selector}}`,
    javaCpu: `process_cpu_usage{${selector}}`,
    heapRatio: `sum(jvm_memory_used_bytes{${selector},area="heap"}) / sum(jvm_memory_max_bytes{${selector},area="heap"})`,
    gcPauseSecondsPerSecond: `sum(rate(jvm_gc_pause_seconds_sum{${selector}}[1m]))`,
    mongoCommandsPerSecond: `sum(rate(mongodb_driver_commands_seconds_count{${selector}}[1m]))`,
    mongoCommandP95Seconds: `histogram_quantile(0.95,sum by(le)(rate(mongodb_driver_commands_seconds_bucket{${selector}}[1m])))`,
    mongoP95ByCollection: `histogram_quantile(0.95,sum by(le,command,collection)(rate(mongodb_driver_commands_seconds_bucket{${selector}}[1m])))`,
    mongoInUse: `sum(mongodb_driver_pool_checkedout{${selector}})`,
    mongoWaiting: `sum(mongodb_driver_pool_waitqueuesize{${selector}})`,
    mongoFailuresPerSecond: `sum(rate(mongodb_driver_commands_seconds_count{${selector},status="FAILED"}[1m])) or vector(0)`,
};

async function observe(start, end) {
    const results = await Promise.allSettled(Object.entries(observabilityQueries).map(async ([name, query]) => {
        const params = new URLSearchParams({ query, start: String(start / 1000), end: String(end / 1000), step: '15s' });
        const body = await json('http://127.0.0.1:9090/api/v1/query_range?' + params);
        assert.equal(body.status, 'success');
        return [name, body.data.result];
    }));
    return Object.fromEntries(results.map((result, index) => result.status === 'fulfilled' ? result.value
        : [Object.keys(observabilityQueries)[index], { unavailable: result.reason.message }]));
}

async function runStage(label, targetRps, seconds, javaPid) {
    if (cancelled) throw Error('Load test cancelled');
    const directory = path.join(output, label);
    fs.mkdirSync(directory);
    const raw = path.join(directory, 'requests.ndjson');
    const log = fs.openSync(path.join(directory, 'k6.log'), 'w');
    const resources = [];
    const health = [];
    let guardReason = null;
    const startedAt = Date.now();
    activeApiPort = await new Promise((resolve, reject) => {
        const server = net.createServer();
        server.once('error', reject);
        server.listen(0, '127.0.0.1', () => {
            const port = server.address().port;
            server.close(() => resolve(port));
        });
    });
    console.log(`START ${label}: ${targetRps} ${breakpoint ? 'VUs, no RPS pacing' : 'RPS'} for ${seconds}s`);
    activeChild = spawn(executable, ['run', '--no-usage-report', '--address', `127.0.0.1:${activeApiPort}`,
        '--summary-mode=full', '--out', 'json=' + raw,
        path.join(__dirname, 'catalog.k6.js')], {
        cwd: root, windowsHide: true, stdio: ['ignore', log, log],
        env: { ...process.env, BASE_URL: base, CATALOG_FIXTURE: path.join(output, 'fixture.json'),
            TARGET_RPS: String(targetRps), DURATION_SECONDS: String(seconds), P95_LIMIT_MS: String(p95Limit),
            SUMMARY_PATH: path.join(directory, 'summary.json'),
            TEST_MODE: breakpoint ? 'breakpoint' : saturation ? 'saturation' : 'slo',
            CONCURRENCY: String(targetRps) },
    });
    const child = activeChild;
    let busy = false;
    let consecutiveHealthFailures = 0;
    const timer = setInterval(async () => {
        if (busy) return;
        busy = true;
        try {
            const sample = await collectResources(child.pid, javaPid);
            if (sample) resources.push(sample);
            if (child.exitCode !== null) return;
            try {
                const response = await json(base + '/api/health', 2000);
                assert(response.success);
                consecutiveHealthFailures = 0;
                health.push({ at: Date.now(), up: true });
            } catch (_) {
                health.push({ at: Date.now(), up: false });
                if (++consecutiveHealthFailures >= 2 && !breakpoint) {
                    guardReason = 'backend_health';
                    await stopK6();
                }
            }
            if (!breakpoint && resources.at(-1)?.freeMemoryMB < 1000) {
                guardReason = 'host_free_memory_below_1000_MB';
                await stopK6();
            }
        } finally { busy = false; }
    }, 5000);
    let exitCode;
    try {
        exitCode = await new Promise((resolve, reject) => {
            child.once('error', reject);
            child.once('exit', resolve);
        });
    } finally {
        clearInterval(timer);
        activeChild = null;
        while (busy) await sleep(50);
        fs.closeSync(log);
    }
    const elapsedMs = Date.now() - startedAt;
    const data = analyze(raw, seconds, elapsedMs, breakpoint ? null : targetRps,
        !cancelled && [0, 99].includes(exitCode));
    const observations = await observe(data.start, data.end);
    const generatorSamples = resources.filter(row => row.processes.some(item => item.pid === child.pid));
    let generatorCpuHostPct = null;
    if (generatorSamples.length >= 2) {
        const first = generatorSamples[0], last = generatorSamples.at(-1);
        const cpu = row => row.processes.find(item => item.pid === child.pid).cpuSeconds;
        generatorCpuHostPct = (cpu(last) - cpu(first)) / ((last.at - first.at) / 1000) / os.cpus().length * 100;
    }
    const result = { label, targetRps: breakpoint ? null : targetRps,
        concurrency: breakpoint ? targetRps : null,
        durationSeconds: seconds, exitCode, ...data, generatorCpuHostPct,
        unfinishedRequests: Math.max(0, data.started - data.completed),
        stopCause: guardReason || (cancelled ? 'user_cancelled' : exitCode === 0 ? 'completed' : `k6_exit_${exitCode}`),
        qualified: !guardReason && data.fullDuration && [0, ...(saturation ? [99] : [])].includes(exitCode)
            && data.started === data.completed && (saturation || data.p95Ms < p95Limit)
            && data.errorRate < 0.01 && data.droppedIterations === 0
            && (breakpoint || (saturation ? data.steadySuccessfulRps : data.achievedRps) >= targetRps * 0.95),
        healthFailures: health.filter(item => !item.up).length,
    };
    result.withinOneSecondSlo = result.qualified && data.p95Ms < p95Limit;
    write(label + '.json', result);
    fs.writeFileSync(path.join(directory, 'resources.json'), JSON.stringify({ resources, health }, null, 2));
    fs.writeFileSync(path.join(directory, 'prometheus.json'), JSON.stringify(observations, null, 2));
    console.log(`END ${label}: actual=${data.achievedRps.toFixed(2)} RPS, steady-valid=${data.steadySuccessfulRps.toFixed(2)} RPS, p95=${data.p95Ms?.toFixed(1)} ms, errors=${(data.errorRate * 100).toFixed(2)}%, dropped=${data.droppedIterations}, ${result.qualified ? 'PASS' : 'FAIL'}`);
    return result;
}

function report(results, metadata, stopReason, confirmation) {
    const measured = results.filter(item => item.label !== 'warmup');
    const passed = measured.filter(item => item.qualified);
    const highest = passed.sort((a, b) => breakpoint
        ? b.steadySuccessfulRps - a.steadySuccessfulRps : b.targetRps - a.targetRps)[0] || null;
    const summary = { ...metadata, results, confirmation, stopReason, highestPassingStep: highest,
        confirmedPassingRps: confirmation?.qualified ? confirmation.targetRps : null,
        confirmedUsefulRps: confirmation?.qualified ? confirmation.steadySuccessfulRps : null,
        confirmedConcurrency: confirmation?.qualified ? confirmation.concurrency : null,
        scope: 'Observed single-instance catalog read workload, Java and native k6 share the Windows host; Atlas/network included. Not concurrent-user capacity or an absolute hardware limit.' };
    write('report.json', summary);
    const rows = [...measured, ...(metadata.confirmationAttempts?.length
        ? metadata.confirmationAttempts : confirmation ? [confirmation] : [])];
    const columns = ['label','concurrency','targetRps','achievedRps','successfulRps','steadySuccessfulRps','p95Ms','p99Ms','errorRate','unfinishedRequests','droppedIterations','qualified'];
    fs.writeFileSync(path.join(output, 'results.csv'), columns.join(',') + '\n' + rows.map(row => columns.map(key => row[key]).join(',')).join('\n'));
    const table = ['| Phase | Load | Actual RPS | Steady valid RPS | p95 ms | Error % | Unfinished | Full |',
        '|---|---:|---:|---:|---:|---:|---:|---|', ...rows.map(item =>
            `| ${item.label} | ${item.concurrency ? item.concurrency + ' VUs' : item.targetRps + ' RPS'} | ${item.achievedRps.toFixed(2)} | ${item.steadySuccessfulRps.toFixed(2)} | ${item.p95Ms?.toFixed(1)} | ${(item.errorRate * 100).toFixed(2)} | ${item.unfinishedRequests} | ${item.fullDuration} |`)];
    const capacity = breakpoint
        ? `Highest clean steady throughput: ${highest?.steadySuccessfulRps?.toFixed(2) ?? 'none'} RPS at ${highest?.concurrency ?? 'none'} VUs. Confirmed valid throughput: ${summary.confirmedUsefulRps?.toFixed(2) ?? 'not confirmed'} RPS.`
        : `Highest passing step: ${highest?.targetRps ?? 'none'} RPS. Confirmed sustained target: ${confirmation?.qualified ? confirmation.targetRps : 'not confirmed'} RPS.`;
    fs.writeFileSync(path.join(output, 'REPORT.md'), [
        '# Miroir catalog load test',
        `Run: ${runId}`,
        `Mode: ${metadata.mode}. Qualification: ${metadata.qualification}.`,
        table.join('\n'),
        capacity,
        `Stop: ${stopReason}`,
        summary.scope,
        'Raw NDJSON, k6 summaries/logs, host process samples and Prometheus queries are retained per phase. Final completions after the load window are included in latency/error statistics but excluded from in-window RPS. Steady throughput uses the final 30 seconds (half the window for shorter runs). Prometheus 1-minute rates overlap phase boundaries. Product-detail analytics, mutations and paid providers are excluded.',
    ].join('\n\n') + '\n');
    fs.writeFileSync(path.join(root, 'work/k6-catalog/latest.json'), JSON.stringify({ directory: output }, null, 2));
}

(async () => {
    const version = await execFileAsync(executable, ['version'], { windowsHide: true });
    const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/live-server-process.json')));
    await json(base + '/api/health');
    assert(breakpoint || os.freemem() >= 1250 * 1024 ** 2,
        'Need at least 1250 MB available RAM before starting; free unused applications and retry.');
    const fixture = await prepareFixture();
    const metadata = { runId, startedAt: new Date().toISOString(), base, k6: version.stdout.trim(), runtime,
        logicalCpus: os.cpus().length, memoryGB: os.totalmem() / 1024 ** 3,
        p95LimitMs: p95Limit, errorLimit: 0.01, stageSeconds: duration,
        cases: fixture.cases.map(({ name, weight }) => ({ name, weight })), smoke,
        mode: breakpoint ? 'breakpoint' : saturation ? 'saturation' : 'slo',
        qualification: breakpoint ? 'Constant VUs, no RPS pacing/cap, latency/error/memory/health measurements do not abort; stop on observed throughput plateau or process failure'
            : saturation ? 'Full run, valid steady throughput >=95% offered, errors <1%, zero dropped/unfinished; latency reported without 1s gate'
            : 'p95 <1s plus delivery/error guards' };
    write('metadata.json', metadata);
    const results = [];
    let stopReason = 'Reached configured maximum rate; absolute capacity not established';
    let confirmation = null;
    try {
        results.push(await runStage('warmup', 1, 15, runtime.pid));
        assert.equal(results[0].errorRate, 0, 'Warmup returned contract or HTTP errors');
        assert(results[0].fullDuration && [0, 99].includes(results[0].exitCode)
            && results[0].unfinishedRequests === 0 && results[0].droppedIterations === 0
            && (breakpoint || results[0].healthFailures === 0 && results[0].p95Ms < 5000),
        'Warmup did not complete safely; no higher load will be started.');
        let badSteps = 0;
        let plateauSteps = 0;
        let bestSteady = 0;
        for (let index = 0; index < rates.length; index++) {
            const rate = rates[index];
            const result = await runStage((breakpoint ? 'vus-' : 'rps-') + rate, rate, duration, runtime.pid);
            results.push(result);
            report(results, metadata, 'In progress', null);
            badSteps = result.qualified ? 0 : badSteps + 1;
            if (!breakpoint && (result.healthFailures >= 2 || result.errorRate >= (saturation ? 0.25 : 0.05)
                || (!saturation && result.p95Ms >= 5000)
                || result.droppedIterations > 0 || !result.fullDuration || result.stopCause.startsWith('host_'))) {
                stopReason = 'Stopped at severe latency/errors, health/resource guard, or insufficient load delivery';
                break;
            }
            if (saturation) {
                plateauSteps = bestSteady > 0 && result.steadySuccessfulRps <= bestSteady * 1.10
                    ? plateauSteps + 1 : 0;
                bestSteady = Math.max(bestSteady, result.steadySuccessfulRps);
                if (plateauSteps >= (breakpoint ? 3 : 2)) {
                    stopReason = `${plateauSteps} increasing load steps added no more than 10% useful steady throughput: observed saturation`;
                    break;
                }
            } else if (badSteps >= 2) { stopReason = 'Two consecutive load steps exceeded the SLO'; break; }
            if (cancelled) { stopReason = 'User cancelled'; break; }
            if (breakpoint) {
                try { process.kill(runtime.pid, 0); } catch (error) {
                    if (error.code === 'ESRCH') { stopReason = 'Backend process exited: observed breakpoint'; break; }
                }
                if (!smoke && !flags.concurrency && index === rates.length - 1) rates.push(rate * 2);
            } else if (saturation) {
                console.log('Recovery interval: 15s, then catalog probe');
                await sleep(15000);
                const probe = await json(base + '/api/catalog/products?limit=1', 10000);
                assert(probe.success, 'Catalog did not recover after a load step');
            }
        }
        const candidates = results.filter(row => row.label !== 'warmup' && row.qualified)
            .sort((a, b) => breakpoint ? b.steadySuccessfulRps - a.steadySuccessfulRps
                : b.targetRps - a.targetRps).slice(0, saturation ? 3 : 1);
        metadata.confirmationAttempts = [];
        if (confirmationSeconds) for (const candidate of candidates) {
            if (cancelled) break;
            console.log('Cooling down for 15 seconds before sustained confirmation');
            await sleep(15000);
            if (!breakpoint) await json(base + '/api/health');
            const load = breakpoint ? candidate.concurrency : candidate.targetRps;
            const label = metadata.confirmationAttempts.length ? `confirmation-load-${load}` : 'confirmation';
            confirmation = await runStage(label, load, confirmationSeconds, runtime.pid);
            metadata.confirmationAttempts.push(confirmation);
            if (confirmation.qualified || confirmation.stopCause.startsWith('host_')) break;
        }
    } finally {
        if (cancelled) stopReason = 'User cancelled';
        report(results, metadata, stopReason, confirmation);
    }
    console.log('Report:', path.join(output, 'REPORT.md'));
})().catch(error => { console.error(error.stack); process.exitCode = 1; });
