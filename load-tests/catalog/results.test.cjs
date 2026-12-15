const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { analyze } = require('./results.cjs');

const start = 1700000000000;
function evaluate(count, seconds, elapsedMs, late = false, targetRps = 1, allowFullDuration = true) {
    const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'miroir-k6-results-'));
    const file = path.join(directory, 'metrics.ndjson');
    const rows = [];
    const add = (metric, value, at) => rows.push({ type: 'Point', metric,
        data: { value, time: new Date(at).toISOString(), tags: { case: 'browse' } } });
    add('catalog_stage_started_at', start, start);
    for (let index = 0; index < count; index++) {
        const afterWindow = late && index === count - 1;
        const at = start + (afterWindow ? 11000 : index * 1000 + 100);
        add('catalog_started', 1, start + index * 1000);
        add('catalog_latency', afterWindow ? 2000 : 100, at);
        add('catalog_errors', afterWindow ? 1 : 0, at);
        add('catalog_completed', 1, at);
        if (!afterWindow) add('catalog_successful', 1, at);
    }
    fs.writeFileSync(file, rows.map(row => JSON.stringify(row)).join('\n'));
    try { return analyze(file, seconds, elapsedMs, targetRps, allowFullDuration); }
    finally { fs.unlinkSync(file); fs.rmdirSync(directory); }
}

test('Late completions affect latency/error statistics but do not inflate active-window RPS', () => {
    const result = evaluate(10, 10, 12000, true);
    assert.equal(result.fullDuration, true);
    assert.equal(result.completed, 10);
    assert.equal(result.completedDuringWindow, 9);
    assert.equal(result.achievedRps, 0.9);
    assert.equal(result.successfulRps, 0.9);
    assert.equal(result.errorRate, 0.1);
    assert(Math.abs(result.p95Ms - 1145) < 0.001);
});

test('A long process startup/drain does not make an aborted short phase qualify as a full run', () => {
    const result = evaluate(5, 60, 70000);
    assert.equal(result.fullDuration, false);
    assert.equal(result.completed, 5);
    assert(result.windowSeconds < 5);
    assert.equal(result.errorRate, 0);
});

test('Full one-request-per-second run preserves observed counts and per-case samples', () => {
    const result = evaluate(60, 60, 61000);
    assert.equal(result.fullDuration, true);
    assert.equal(result.started, 60);
    assert.equal(result.achievedRps, 1);
    assert.equal(result.perCase.browse.count, 60);
    assert.equal(result.p99Ms, 100);
    assert.equal(result.droppedIterations, 0);
});

test('Closed model has no offered RPS requirement', () => {
    const result = evaluate(5, 60, 61000, false, null);
    assert.equal(result.fullDuration, true);
    assert.equal(result.achievedRps, 5 / 60);
});

test('Forced stop remains incomplete even when process drain exceeds duration', () => {
    const result = evaluate(5, 60, 70000, false, null, false);
    assert.equal(result.fullDuration, false);
});
