// Read-only sequential latency sample. No mutations, providers or product-detail analytics.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { performance } = require('node:perf_hooks');
const { createHash } = require('node:crypto');
const mode = process.argv[2];
assert(['before', 'after'].includes(mode));
const root = path.resolve(__dirname, '..');
const base = 'http://127.0.0.1:5003';
async function get(route) {
    const start = performance.now();
    const response = await fetch(base + route, { signal: AbortSignal.timeout(15000) });
    assert.equal(response.status, 200);
    const body = await response.json();
    assert(body.success && body.code === 200);
    return { ms: performance.now() - start, body };
}
(async () => {
    const probe = await get('/api/catalog/products?page=1&limit=12');
    assert(probe.body.result.products.length);
    const shopId = probe.body.result.products[0].shopId;
    const results = [];
    for (const route of [
        '/api/catalog/products?page=1&limit=12',
        '/api/catalog/products?page=2&limit=12',
        '/api/catalog/outfits?page=1&limit=12',
        '/api/catalog/shops/' + encodeURIComponent(shopId),
    ]) {
        const samples = [];
        for (let i = 0; i < 10; i++) samples.push(await get(route));
        const durations = samples.map(item => item.ms).sort((a, b) => a - b);
        results.push({
            route, samples: samples.length, firstMs: samples[0].ms,
            medianMs: (durations[4] + durations[5]) / 2,
            p95Ms: durations[8] + (durations[9] - durations[8]) * .55,
            hash: createHash('sha256').update(JSON.stringify(samples[0].body)).digest('hex'),
        });
    }
    const file = path.join(root, 'work', 'redis-cache-live-' + mode + '.json');
    fs.writeFileSync(file, JSON.stringify({ mode, at: new Date().toISOString(), base, results,
        scope: 'Sequential repeated public GETs, 10 samples per route. Not maximum throughput or cold-key capacity.' }, null, 2));
    for (const row of results) console.log(row.route, 'median', row.medianMs.toFixed(1), 'ms; p95', row.p95Ms.toFixed(1), 'ms');
})().catch(error => { console.error(error.message); process.exitCode = 1; });
