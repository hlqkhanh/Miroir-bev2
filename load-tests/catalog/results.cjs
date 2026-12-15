const fs = require('node:fs');
const assert = require('node:assert/strict');

function percentile(values, p) {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const position = (sorted.length - 1) * p / 100;
    const low = Math.floor(position);
    return sorted[low] + (sorted[Math.ceil(position)] - sorted[low]) * (position - low);
}

function analyze(raw, seconds, elapsedMs, targetRps, allowFullDuration = true) {
    const points = fs.readFileSync(raw, 'utf8').split(/\r?\n/).filter(Boolean).map(line => JSON.parse(line))
        .filter(row => row.type === 'Point');
    const values = metric => points.filter(row => row.metric === metric);
    const start = values('catalog_stage_started_at')[0]?.data.value;
    assert(Number.isFinite(start), 'No k6 scenario start marker was recorded');
    const last = Math.max(...values('catalog_latency').map(row => Date.parse(row.data.time)));
    const offered = values('catalog_started').length;
    const dropped = values('dropped_iterations').reduce((n, row) => n + row.data.value, 0);
    const fullDuration = allowFullDuration && elapsedMs >= seconds * 1000 - 250
        && (targetRps == null || offered + dropped >= targetRps * seconds * 0.99 - 1);
    const windowSeconds = fullDuration ? seconds : Math.max(1, (last - start + 1) / 1000);
    const inside = row => Date.parse(row.data.time) < start + windowSeconds * 1000;
    const steadySeconds = Math.min(30, windowSeconds / 2);
    const steady = row => inside(row)
        && Date.parse(row.data.time) >= start + (windowSeconds - steadySeconds) * 1000;
    const latencies = values('catalog_latency').map(row => row.data.value);
    assert(latencies.length > 0, 'No completed requests were recorded');
    assert.equal(values('catalog_errors').length, latencies.length, 'Incomplete request error samples');
    assert.equal(values('catalog_completed').length, latencies.length, 'Incomplete completion samples');
    const errors = values('catalog_errors');
    const cases = {};
    for (const row of values('catalog_latency')) (cases[row.data.tags.case] ||= []).push(row.data.value);
    return {
        start, end: start + windowSeconds * 1000, fullDuration, windowSeconds,
        started: values('catalog_started').length,
        completed: values('catalog_completed').length,
        completedDuringWindow: values('catalog_completed').filter(inside).length,
        achievedRps: values('catalog_completed').filter(inside).length / windowSeconds,
        successfulRps: values('catalog_successful').filter(inside).length / windowSeconds,
        steadyWindowSeconds: steadySeconds,
        steadyCompletedRps: values('catalog_completed').filter(steady).length / steadySeconds,
        steadySuccessfulRps: values('catalog_successful').filter(steady).length / steadySeconds,
        errorRate: errors.filter(row => row.data.value > 0).length / Math.max(errors.length, 1),
        droppedIterations: dropped,
        avgMs: latencies.reduce((n, value) => n + value, 0) / Math.max(latencies.length, 1),
        p50Ms: percentile(latencies, 50), p95Ms: percentile(latencies, 95), p99Ms: percentile(latencies, 99),
        maxMs: latencies.length ? Math.max(...latencies) : null,
        perCase: Object.fromEntries(Object.entries(cases).map(([key, list]) => [key, {
            count: list.length, p95Ms: percentile(list, 95), p99Ms: percentile(list, 99),
        }])),
    };
}

module.exports = { analyze, percentile };
