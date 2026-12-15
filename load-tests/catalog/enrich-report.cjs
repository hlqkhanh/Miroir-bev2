const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '../..');

function finiteValues(series) {
    return Array.isArray(series) ? series.flatMap(row => row.values || [])
        .map(([, value]) => Number(value)).filter(Number.isFinite) : [];
}
function maximum(series, multiplier = 1) {
    const values = finiteValues(series);
    return values.length ? Math.max(...values) * multiplier : null;
}
function average(series) {
    const values = finiteValues(series);
    return values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null;
}
const display = value => value == null ? 'N/A' : Number(value).toFixed(2);

function enrich(directory) {
    const reportFile = path.join(directory, 'report.json');
    const report = JSON.parse(fs.readFileSync(reportFile));
    assert.notEqual(report.stopReason, 'In progress', 'Wait for the load test to finish before summarizing.');
    const phases = [...report.results.filter(row => row.label !== 'warmup'),
        ...(report.confirmationAttempts?.length ? report.confirmationAttempts
            : report.confirmation ? [report.confirmation] : [])];
    const perCase = [];
    const resources = [];
    for (const phase of phases) {
        const folder = path.join(directory, phase.label);
        const summary = JSON.parse(fs.readFileSync(path.join(folder, 'summary.json')));
        const host = JSON.parse(fs.readFileSync(path.join(folder, 'resources.json')));
        const prometheus = JSON.parse(fs.readFileSync(path.join(folder, 'prometheus.json')));
        const points = fs.readFileSync(path.join(folder, 'requests.ndjson'), 'utf8').split(/\r?\n/)
            .filter(Boolean).map(line => JSON.parse(line))
            .filter(row => row.type === 'Point');
        const errorSamples = points.filter(row => row.metric === 'catalog_errors');
        const startedSamples = points.filter(row => row.metric === 'catalog_started');
        phase.unfinishedRequests = Math.max(0, phase.started - phase.completed);
        phase.minimumHostFreeMB = host.resources.length
            ? Math.min(...host.resources.map(row => row.freeMemoryMB)) : null;
        if (!phase.stopCause) {
            phase.stopCause = phase.exitCode === 0 ? 'completed'
                : phase.exitCode === 103 && phase.minimumHostFreeMB < 1000 && phase.healthFailures === 0
                    ? 'host_memory_guard_inferred_from_samples' : `k6_exit_${phase.exitCode}`;
        }
        for (const [name, values] of Object.entries(phase.perCase)) {
            const errors = errorSamples.filter(row => row.data.tags.case === name && row.data.value > 0).length;
            const started = startedSamples.filter(row => row.data.tags.case === name).length;
            perCase.push({ phase: phase.label, name, ...values, errors, errorRate: errors / values.count,
                started, unfinished: Math.max(0, started - values.count) });
        }
        const generatorRss = host.resources.flatMap(sample => sample.processes)
            .filter(process => process.pid !== report.runtime.pid).map(process => process.workingSetMB);
        resources.push({ phase: phase.label, concurrency: phase.concurrency, targetRps: phase.targetRps,
            failedScrapeSamples: finiteValues(prometheus.up).filter(value => value === 0).length,
            mongoPoolSampleCount: finiteValues(prometheus.mongoInUse).length,
            javaCpuMaxPct: maximum(prometheus.javaCpu, 100),
            heapMaxPct: maximum(prometheus.heapRatio, 100),
            mongoCommandP95MaxMs: maximum(prometheus.mongoCommandP95Seconds, 1000),
            mongoCommandsPerSecondAvg: average(prometheus.mongoCommandsPerSecond),
            mongoWaitingMax: maximum(prometheus.mongoWaiting),
            mongoInUseMax: maximum(prometheus.mongoInUse),
            generatorCpuHostPct: phase.generatorCpuHostPct,
            generatorWorkingSetMaxMB: generatorRss.length ? Math.max(...generatorRss) : null,
            receivedMB: (summary.metrics?.data_received?.values?.count || 0) / 1024 ** 2,
        });
    }
    const first = report.results[0].start;
    const last = Math.max(...phases.map(row => row.end));
    report.timeRange = { from: first, to: last,
        apiDashboard: `http://localhost:3000/d/miroir-api?from=${first}&to=${last}`,
        mongoDashboard: `http://localhost:3000/d/miroir-mongodb-client?from=${first}&to=${last}` };
    report.perCaseResults = perCase;
    report.resourceResults = resources;
    if (report.mode === 'breakpoint') {
        report.peakObserved = phases.filter(row => row.fullDuration)
            .sort((left, right) => right.steadySuccessfulRps - left.steadySuccessfulRps)[0] || null;
    }
    fs.writeFileSync(reportFile, JSON.stringify(report, null, 2));
    const columns = ['phase','name','started','count','unfinished','errors','errorRate','p95Ms','p99Ms'];
    fs.writeFileSync(path.join(directory, 'per-case.csv'), columns.join(',') + '\n'
        + perCase.map(row => columns.map(key => row[key]).join(',')).join('\n'));
    fs.writeFileSync(path.join(directory, 'resources.csv'), Object.keys(resources[0] || {}).join(',') + '\n'
        + resources.map(row => Object.values(row).join(',')).join('\n'));
    const details = [
        '\n<!-- details -->',
        '\n## Completion and stop reasons',
        ['saturation', 'breakpoint'].includes(report.mode) ? '\nNo 1-second latency gate. Useful steady throughput counts valid responses in the final 30 seconds. Breakpoint mode uses constant VUs without RPS pacing or latency/error/memory/health aborts.' : '',
        '\n| Phase | Started | Completed | Unfinished on stop | Dropped before sending | Full duration | Stop cause |',
        '|---|---:|---:|---:|---:|---|---|',
        ...phases.map(row => `| ${row.label} | ${row.started} | ${row.completed} | ${row.unfinishedRequests} | ${row.droppedIterations} | ${row.fullDuration} | ${row.stopCause} |`),
        '\nError rates and latency percentiles describe completed requests only. Unfinished requests on a forced stop are shown separately; zero errors does not mean the offered load was fully served. Aborted phases are not sustained-capacity measurements.',
        '\n## Grafana windows',
        `\n[API & JVM](${report.timeRange.apiDashboard}) · [MongoDB client](${report.timeRange.mongoDashboard})`,
        '\n## Route variants',
        '\n| Phase | Case | Requests | Errors | p95 ms | p99 ms |',
        '|---|---|---:|---:|---:|---:|',
        ...perCase.map(row => `| ${row.phase} | ${row.name} | ${row.count} | ${row.errors} | ${display(row.p95Ms)} | ${display(row.p99Ms)} |`),
        '\n## Backend and generator resources',
        '\n| Phase | Java CPU max % | Heap max % | Mongo p95 max ms | Mongo ops/s avg | Pool wait max | Generator CPU host % | Generator RSS MB |',
        '|---|---:|---:|---:|---:|---:|---:|---:|',
        ...resources.map(row => `| ${row.phase} | ${display(row.javaCpuMaxPct)} | ${display(row.heapMaxPct)} | ${display(row.mongoCommandP95MaxMs)} | ${display(row.mongoCommandsPerSecondAvg)} | ${display(row.mongoWaitingMax)} | ${display(row.generatorCpuHostPct)} | ${display(row.generatorWorkingSetMaxMB)} |`),
        '\nMongo duration includes driver/network time and batches. No database-server CPU/RAM claim is made. API/DB correlation alone does not identify a specific slow query. Prometheus samples every 15s and its rolling rates overlap phase boundaries. Generator CPU is normalized to all host logical CPUs.',
        ...resources.filter(row => row.failedScrapeSamples > 0).map(row =>
            `\nScrape gaps in ${row.phase}: ${row.failedScrapeSamples} failed samples; only ${row.mongoPoolSampleCount} Mongo pool samples available. Observed resource maxima are incomplete and cannot establish the true peak.`),
    ].join('\n');
    const markdown = path.join(directory, 'REPORT.md');
    let original = fs.readFileSync(markdown, 'utf8').split('<!-- details -->')[0];
    if (report.mode === 'breakpoint') {
        const peak = report.peakObserved;
        const confirmation = report.confirmation;
        original = original.replace(/Highest passing step:.*?RPS\.\n/,
            `Peak observed valid steady throughput: ${display(peak?.steadySuccessfulRps)} RPS at ${peak?.concurrency} VUs. `
            + `Confirmation: ${display(confirmation?.steadySuccessfulRps)} valid RPS at ${confirmation?.concurrency} VUs; `
            + `full duration: ${confirmation?.fullDuration}; errors: ${display((confirmation?.errorRate || 0) * 100)}%.\n`);
    }
    fs.writeFileSync(markdown, original + details);
    console.log('Enriched report:', markdown);
    return report;
}

if (require.main === module) {
    const latest = JSON.parse(fs.readFileSync(path.join(root, 'work/k6-catalog/latest.json')));
    enrich(process.argv[2] ? path.resolve(process.argv[2]) : latest.directory);
}
module.exports = { enrich };
