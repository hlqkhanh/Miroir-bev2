// Mutations and outage injection are restricted to the existing localhost fixture.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const root = path.resolve(__dirname, '..');
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
const base = 'http://127.0.0.1:5001';
const metricsToken = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const results = [];
let ownerToken;
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
async function api(route, method = 'GET', body, token) {
    const response = await fetch(base + '/api' + route, {
        method, headers: { ...(body ? { 'Content-Type': 'application/json' } : {}),
            ...(token ? { Authorization: 'Bearer ' + token } : {}) },
        ...(body ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(15000),
    });
    assert.equal(response.status, 200, method + ' ' + route);
    const value = await response.json();
    assert(value.success && value.code === 200);
    return value.result;
}
async function metrics() {
    const response = await fetch(base + '/actuator/prometheus', {
        headers: { Authorization: 'Bearer ' + metricsToken }, signal: AbortSignal.timeout(5000),
    });
    assert.equal(response.status, 200);
    const text = await response.text();
    const sum = (name, tag) => text.split('\n')
        .filter(line => line.startsWith(name + '{') && (!tag || line.includes(tag)))
        .reduce((total, line) => total + Number(line.split('}')[1].trim()), 0);
    return { hit: sum('miroir_catalog_cache_requests_total', 'result="hit"'),
        miss: sum('miroir_catalog_cache_requests_total', 'result="miss"'),
        coalesced: sum('miroir_catalog_cache_requests_total', 'result="coalesced"'),
        redisErrors: sum('miroir_catalog_cache_requests_total', 'result="redis_error"'),
        mongoCommands: sum('mongodb_driver_commands_seconds_count') };
}
async function check(name, action) {
    await action(); results.push({ name, status: 'passed' }); console.log('PASS', name);
}
const compose = (...args) => execFileSync('docker', ['compose', '-f', path.join(root, 'cache/compose.yml'), ...args],
    { cwd: root, windowsHide: true, stdio: 'pipe', timeout: 30000 });
(async () => {
    const listening = execFileSync('powershell.exe', ['-NoProfile', '-Command',
        '@(Get-NetTCPConnection -State Listen -LocalPort 5003 -ErrorAction SilentlyContinue).Count'],
        { windowsHide: true, encoding: 'utf8' }).trim();
    assert.equal(listening, '0', 'Run outage injection before starting the real Atlas runtime.');
    ownerToken = (await api('/shop-auth/login', 'POST', { email: state.accounts.owner, password: state.password })).token;
    const route = '/catalog/products?page=1&limit=48&shopId=e2e-shop';
    const original = (await api('/shop-products/e2e-top', 'GET', null, ownerToken)).name;
    try {
        await check('Repeated identical public GET is served from Redis without Mongo reads', async () => {
            const first = await api(route);
            const before = await metrics();
            const second = await api(route);
            const after = await metrics();
            assert.deepEqual(second, first);
            assert(after.hit > before.hit);
            assert.equal(after.mongoCommands, before.mongoCommands);
        });
        await check('Product update immediately invalidates list payload after commit', async () => {
            const name = original + ' Cache check';
            await api('/shop-products/e2e-top', 'PUT', { name }, ownerToken);
            const result = await api(route);
            assert.equal(result.products.find(p => p.id === 'e2e-top').name, name);
        });
        await check('Concurrent identical misses avoid one DB load per request', async () => {
            await api('/shop-products/e2e-top', 'PUT', { name: original }, ownerToken);
            const before = await metrics();
            const values = await Promise.all(Array.from({ length: 30 }, () => api(route)));
            const after = await metrics();
            values.forEach(value => assert.deepEqual(value, values[0]));
            assert.equal(after.miss - before.miss, 1);
            assert(after.hit + after.coalesced - before.hit - before.coalesced >= 29);
            assert(after.mongoCommands - before.mongoCommands < 30);
        });
        await check('Pagination and search do not reuse another query result', async () => {
            const page = await api('/catalog/products?page=2&limit=1');
            assert.equal(page.pagination.page, 2);
            assert.equal(page.pagination.limit, 1);
            const empty = await api('/catalog/products?search=cache-test-nonexistent-92762841');
            assert.equal(empty.products.length, 0);
        });
        await check('Entry expires and causes a fresh load', async () => {
            await api(route);
            const before = await metrics();
            await sleep(2400); // Fixture TTL is 2 seconds plus at most 10% jitter.
            await api(route);
            assert((await metrics()).miss > before.miss);
        });
        await check('Product detail still appends analytics on every request', async () => {
            for (let i = 0; i < 3; i++) await api('/catalog/products/e2e-top');
            const before = await metrics();
            await api('/catalog/products/e2e-top');
            const after = await metrics();
            assert(after.mongoCommands > before.mongoCommands);
            assert.equal(after.hit, before.hit + 1);
        });
        await check('Redis outage preserves API and health; writes remain visible after recovery', async () => {
            const before = await metrics();
            compose('stop', 'redis');
            try {
                await api('/shop-products/e2e-top', 'PUT', { name: original + ' Outage' }, ownerToken);
                const result = await api(route);
                assert.equal(result.products.find(p => p.id === 'e2e-top').name, original + ' Outage');
                await api('/health');
                const health = await fetch(base + '/actuator/health');
                assert.equal((await health.json()).status, 'UP');
                assert((await metrics()).redisErrors > before.redisErrors);
            } finally { compose('up', '-d', '--wait'); }
            await sleep(1200);
            assert.equal((await api(route)).products.find(p => p.id === 'e2e-top').name, original + ' Outage');
            await api(route);
        });
    } finally {
        compose('up', '-d', '--wait');
        await api('/shop-products/e2e-top', 'PUT', { name: original }, ownerToken);
    }
    const output = path.join(root, 'work/redis-cache-http-validation.json');
    fs.writeFileSync(output, JSON.stringify({ at: new Date().toISOString(), base, database: state.dbName, results }, null, 2));
    console.log(results.length, 'cache HTTP checks passed');
})().catch(error => { console.error(error.stack); process.exitCode = 1; });
