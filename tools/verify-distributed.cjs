// Mutations/outages are restricted to the existing localhost Mongo fixture.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const { execFileSync } = require('node:child_process');
const { randomUUID, createHash } = require('node:crypto');
const root = path.resolve(__dirname, '..');
const { MongoClient } = createRequire(path.join(root, '../miroir/backend/package.json'))('mongodb');
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
const metadata = () => JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
assert.equal(metadata().fixture, true);
const token = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const client = new MongoClient(state.uri);
const runId = 'cluster-' + randomUUID();
const checks = [];
const coordination = [];
const orderIds = [];
let db, ownerToken, userToken, product, jobId;
let views = 0;
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const compose = (...args) => execFileSync('docker', ['compose', '-f', 'cache/compose.yml', ...args], { cwd: root, windowsHide: true, stdio: 'pipe' });

function redis(...args) {
    return execFileSync('docker', ['compose', '-f', 'cache/compose.yml', 'exec', '-T', 'redis', 'redis-cli', '--raw', ...args],
        { cwd: root, windowsHide: true, encoding: 'utf8', stdio: 'pipe' }).trimEnd();
}
function detailKeys() {
    const prefix = `miroir:catalog:${state.dbName}:v4:`;
    const generation = redis('GET', prefix + 'generation');
    assert(generation);
    const key = ['product-detail', product.id].map(value => `${value.length}:${value}`).join('');
    const suffix = generation + ':' + createHash('sha256').update(key).digest('hex');
    return { data: prefix + 'data:' + suffix, lock: prefix + 'lock:' + suffix };
}
function softExpire(key) {
    const script = "local v=redis.call('GET',KEYS[1]); if not v then return 0 end; local p=string.find(v,'\\n',1,true); if not p then return 0 end; redis.call('SET',KEYS[1],'0\\n'..string.sub(v,p+1),'KEEPTTL'); return 1";
    assert.equal(redis('EVAL', script, '1', key), '1');
}
function holdFixtureLock(key, owner) {
    const script = "if redis.call('EXISTS',KEYS[1]) == 1 then return 0 end; redis.call('HSET',KEYS[1],ARGV[1],1); redis.call('PEXPIRE',KEYS[1],15000); return 1";
    assert.equal(redis('EVAL', script, '1', key, owner), '1');
}
function releaseFixtureLock(key, owner) {
    redis('EVAL', "if redis.call('HEXISTS',KEYS[1],ARGV[1]) == 1 then return redis.call('DEL',KEYS[1]) end; return 0", '1', key, owner);
}

async function request(port, route, { method = 'GET', body, auth } = {}) {
    const response = await fetch(`http://127.0.0.1:${port}/api${route}`, {
        method, headers: { ...(body ? { 'Content-Type': 'application/json' } : {}),
            ...(auth ? { Authorization: 'Bearer ' + auth } : {}) },
        ...(body ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(30000),
    });
    const value = await response.json();
    assert.equal(value.code, response.status, route);
    return { status: response.status, result: value.result, message: value.message,
        instance: response.headers.get('x-instance-id'), retryAfter: response.headers.get('retry-after') };
}
async function api(port, route, options) {
    const value = await request(port, route, options);
    assert(value.status < 400, `${route}: ${value.status} ${value.message}`);
    return value.result;
}
async function detail(port) {
    const result = await api(port, '/catalog/products/' + product.id);
    views++;
    return result;
}
async function patch(port, body) {
    product = await api(port, '/shop-products/' + product.id, { method: 'PUT', auth: ownerToken, body });
}
async function metrics(port) {
    const response = await fetch(`http://127.0.0.1:${port}/actuator/prometheus`, { headers: { Authorization: 'Bearer ' + token } });
    assert.equal(response.status, 200);
    const lines = (await response.text()).split('\n');
    const count = (name, tag) => lines.filter(line => line.startsWith(name + '{') && line.includes(tag))
        .reduce((sum, line) => sum + Number(line.slice(line.indexOf('}') + 1).trim()), 0);
    return { productLoads: count('miroir_catalog_cache_loads_total', 'resource="product"'),
        catalogLoads: count('miroir_catalog_cache_loads_total', 'resource="catalog"'),
        hit: count('miroir_catalog_product_cache_requests_total', 'result="hit"'),
        notAdmitted: count('miroir_catalog_product_cache_requests_total', 'result="not_admitted"'),
        stale: count('miroir_catalog_product_cache_requests_total', 'result="stale"') };
}
async function check(name, action) {
    await action();
    checks.push({ name, status: 'passed' });
    console.log('PASS', name);
}
function stop(id) {
    const process = metadata().instances.find(instance => instance.id === id);
    execFileSync('pwsh.exe', ['-NoProfile', '-Command',
        `$p=Get-CimInstance Win32_Process -Filter 'ProcessId=${process.pid}'; if($p -and $p.CommandLine.Contains('work/distributed/miroir.jar')){Stop-Process -Id ${process.pid}}else{throw 'Unexpected process'}`],
        { cwd: root, windowsHide: true, stdio: 'pipe' });
}
function restart(id) {
    const log = fs.openSync(path.join(root, 'work/distributed-restart-' + id + '.log'), 'a');
    try {
        execFileSync('pwsh.exe', ['-NoProfile', '-File', 'tools/start-distributed.ps1', '-Fixture', '-OnlyInstance', id],
            { cwd: root, windowsHide: true, stdio: ['ignore', log, log], timeout: 120000 });
    } finally { fs.closeSync(log); }
}

(async () => {
    await client.connect(); db = client.db(state.dbName);
    ownerToken = (await api(5101, '/shop-auth/login', { method: 'POST', body: { email: state.accounts.owner, password: state.password } })).token;
    userToken = (await api(5102, '/user-auth/login', { method: 'POST', body: { email: state.accounts.customer, password: state.password } })).token;
    product = await api(5101, '/shop-products', { method: 'POST', auth: ownerToken, body: {
        shopId: 'e2e-shop', name: runId, category: 'Top', description: 'Cluster fixture', gender: 'unisex',
        price: 210000, status: 'published', availability: 'in_stock', colors: ['White'], sizes: ['M'],
        variants: [{ id: runId + '-v', sku: runId, color: 'White', size: 'M', active: true, stockQuantity: 1, costPrice: 100000 }],
    } });
    try {
        await check('Nginx distributes requests to both APIs, never the worker', async () => {
            const ids = new Set();
            for (let i = 0; i < 20; i++) ids.add((await request(5001, '/health')).instance);
            assert.deepEqual([...ids].sort(), ['api-1', 'api-2']);
        });
        await check('Shared detail payload, independent RAM admission and one view per request', async () => {
            for (let i = 0; i < 3; i++) await detail(5101);
            const before = await metrics(5102);
            await detail(5102);
            assert.equal((await metrics(5102)).hit, before.hit + 1);
            await patch(5101, { description: 'invalidate shared payload' });
            const cold = await metrics(5102);
            assert.equal((await detail(5102)).description, 'invalidate shared payload');
            assert.equal((await metrics(5102)).notAdmitted, cold.notAdmitted + 1);
            await detail(5101);
            await detail(5102);
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), views);
        });
        await check('Writes from either API invalidate the other API including list/search', async () => {
            const route = '/catalog/products?search=' + encodeURIComponent(runId);
            await api(5101, route); await api(5102, route);
            await patch(5102, { name: runId + '-updated', price: 225000 });
            assert.equal((await detail(5101)).price, 225000);
            assert.equal((await api(5101, route)).products[0].name, runId + '-updated');
        });
        await check('Forty simultaneous detail reads across JVMs use one loader and preserve every view', async () => {
            for (const port of [5101, 5102]) for (let i = 0; i < 3; i++) await detail(port);
            await patch(5101, { description: 'Distributed lock concurrent detail' });
            const before = (await metrics(5101)).productLoads + (await metrics(5102)).productLoads;
            const beforeViews = views;
            await Promise.all(Array.from({ length: 40 }, (_, i) => detail(i % 2 ? 5101 : 5102)));
            const after = (await metrics(5101)).productLoads + (await metrics(5102)).productLoads;
            assert.equal(after - before, 1, 'Only one product loader may execute in the normal shared miss');
            assert.equal(views - beforeViews, 40);
            coordination.push({ scope: 'product-detail', requests: 40, loaders: after - before, views: views - beforeViews });
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), views);
        });
        await check('List/search, outfits and public shop misses are coordinated by the common adapter', async () => {
            const routes = [
                '/catalog/products?search=' + encodeURIComponent(runId) + '&limit=11',
                '/catalog/outfits?limit=11',
                '/catalog/shops/e2e-shop',
            ];
            for (const route of routes) {
                await patch(5101, { description: 'Cold cache for ' + route });
                const before = (await metrics(5101)).catalogLoads + (await metrics(5102)).catalogLoads;
                await Promise.all(Array.from({ length: 20 }, (_, i) => api(i % 2 ? 5101 : 5102, route)));
                const after = (await metrics(5101)).catalogLoads + (await metrics(5102)).catalogLoads;
                assert.equal(after - before, 1, 'Exactly one cache loader for ' + route);
                coordination.push({ scope: route, requests: 20, loaders: after - before });
            }
        });
        await check('Stale reads return last good payload while refresh is locked; one background loader replaces it', async () => {
            await patch(5101, { price: 225000 });
            for (const port of [5101, 5102]) for (let i = 0; i < 3; i++) await detail(port);
            const keys = detailKeys();
            await db.collection('products').updateOne({ id: product.id }, { $set: { price: 235000 } });
            softExpire(keys.data);
            const owner = runId + '-held-refresh';
            holdFixtureLock(keys.lock, owner);
            const before = (await metrics(5101)).productLoads + (await metrics(5102)).productLoads;
            const beforeViews = await db.collection('shop_events').countDocuments({ productId: product.id });
            try {
                const responses = await Promise.all(Array.from({ length: 40 }, (_, i) => detail(i % 2 ? 5101 : 5102)));
                assert(responses.every(value => value.price === 225000));
                assert.equal((await metrics(5101)).productLoads + (await metrics(5102)).productLoads, before);
                assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), beforeViews + 40);
            } finally { releaseFixtureLock(keys.lock, owner); }
            const responses = await Promise.all([detail(5101), detail(5102)]);
            assert(responses.every(value => value.price === 225000 || value.price === 235000));
            let refreshed = false;
            for (let i = 0; i < 60; i++) {
                const raw = redis('GET', keys.data);
                if (raw && JSON.parse(raw.slice(raw.indexOf('\n') + 1)).price === 235000) { refreshed = true; break; }
                await sleep(50);
            }
            assert(refreshed, 'Background refresh did not publish the latest DB value');
            assert.equal((await metrics(5101)).productLoads + (await metrics(5102)).productLoads - before, 1);
            assert.equal((await detail(5102)).price, 235000);
            coordination.push({ scope: 'stale-while-revalidate', staleRequests: 40, staleViews: 40, blockedRefreshLoads: 0, refreshLoaders: 1 });
        });
        await check('Forty cold requests timeout with 503 and Retry-After without DB fallback or view events', async () => {
            await patch(5101, { description: 'Cold timeout fixture' });
            const keys = detailKeys();
            const owner = runId + '-held-cold';
            holdFixtureLock(keys.lock, owner);
            const before = (await metrics(5101)).productLoads + (await metrics(5102)).productLoads;
            const beforeViews = await db.collection('shop_events').countDocuments({ productId: product.id });
            try {
                const responses = await Promise.all(Array.from({ length: 40 }, (_, i) =>
                    request(i % 2 ? 5101 : 5102, '/catalog/products/' + product.id)));
                assert(responses.every(value => value.status === 503 && value.retryAfter === '1'));
                assert.equal((await metrics(5101)).productLoads + (await metrics(5102)).productLoads, before);
                assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), beforeViews);
                coordination.push({ scope: 'cold-timeout', requests: 40, status503: 40, fallbackLoaders: 0, views: 0 });
            } finally { releaseFixtureLock(keys.lock, owner); }
            await detail(5101);
        });
        await check('Generation invalidation prevents serving a stale product after it is archived', async () => {
            for (let i = 0; i < 3; i++) await detail(5101);
            softExpire(detailKeys().data);
            await patch(5102, { status: 'archived' });
            const beforeViews = await db.collection('shop_events').countDocuments({ productId: product.id });
            try {
                for (const port of [5101, 5102]) {
                    assert.equal((await request(port, '/catalog/products/' + product.id)).status, 404);
                }
                assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), beforeViews);
            } finally { await patch(5101, { status: 'published' }); }
        });
        await check('Chat is disabled and worker does not serve public APIs', async () => {
            assert.equal((await request(5101, '/chat/conversations', { auth: userToken })).status, 503);
            assert.equal((await request(5102, '/shop-chat/conversations', { auth: ownerToken })).status, 503);
            assert.equal((await request(5103, '/catalog/products')).status, 503);
            assert.equal((await fetch('http://127.0.0.1:5001/socket.io/?EIO=4&transport=polling')).status, 503);
        });
        const address = await db.collection('user_addresses').findOne({ userId: 'e2e-user-customer' });
        assert(address);
        const checkout = key => ({ idempotencyKey: key, addressId: address.id, addressVersion: 'v2',
            paymentMethods: { [product.shopId]: 'cash' },
            buyNowItems: [{ productId: product.id, variantId: product.variants[0].id, quantity: 1 }] });
        await check('Two JVMs racing for the final item cannot oversell', async () => {
            const results = await Promise.all([5101, 5102].map((port, i) => request(port, '/orders/checkout', {
                method: 'POST', auth: userToken, body: checkout(runId + '-race-' + i),
            })));
            assert.deepEqual(results.map(result => result.status).sort(), [201, 409]);
            const order = results.find(result => result.status === 201).result[0]; orderIds.push(order.id);
            assert.equal((await db.collection('products').findOne({ id: product.id })).variants[0].stockQuantity, 0);
            assert.equal(await db.collection('orders').countDocuments({ 'items.productId': product.id }), 1);
            await api(5102, '/orders/me/' + order.id + '/cancel', { method: 'POST', auth: userToken, body: { reason: 'Fixture cleanup' } });
        });
        await check('Same idempotency key across JVMs creates one order and decrements once', async () => {
            const key = runId + '-same';
            const results = await Promise.all([5101, 5102].map(port => request(port, '/orders/checkout', {
                method: 'POST', auth: userToken, body: checkout(key),
            })));
            assert(results.some(result => result.status === 201));
            const replay = await api(5102, '/orders/checkout', { method: 'POST', auth: userToken, body: checkout(key) });
            assert.equal(await db.collection('orders').countDocuments({ checkoutIdempotencyKey: key }), 1);
            const order = replay[0]; orderIds.push(order.id);
            for (const result of results.filter(result => result.status === 201)) assert.equal(result.result[0].id, order.id);
            assert.equal((await db.collection('products').findOne({ id: product.id })).variants[0].stockQuantity, 0);
            await api(5101, '/orders/me/' + order.id + '/cancel', { method: 'POST', auth: userToken, body: { reason: 'Fixture cleanup' } });
        });
        await check('Checkout reads current DB price despite stale shared detail payload', async () => {
            await patch(5101, { price: 225000 });
            for (const port of [5101, 5102]) for (let i = 0; i < 3; i++) await detail(port);
            await db.collection('products').updateOne({ id: product.id }, { $set: { price: 275000 } });
            assert.equal((await detail(5102)).price, 225000, 'Test must actually keep a stale payload');
            const orders = await api(5101, '/orders/checkout', { method: 'POST', auth: userToken, body: checkout(runId + '-price') });
            orderIds.push(orders[0].id);
            assert.equal(orders[0].items[0].unitPrice, 275000);
            await api(5102, '/orders/me/' + orders[0].id + '/cancel', { method: 'POST', auth: userToken, body: { reason: 'Fixture cleanup' } });
        });
        await check('Checkout rejects DB stock zero despite a cached positive stock', async () => {
            for (const port of [5101, 5102]) for (let i = 0; i < 3; i++) await detail(port);
            await db.collection('products').updateOne({ id: product.id }, { $set: { 'variants.0.stockQuantity': 0 } });
            assert((await detail(5101)).variants[0].stockQuantity > 0);
            const before = await db.collection('orders').countDocuments({ 'items.productId': product.id });
            const rejected = await request(5102, '/orders/checkout', { method: 'POST', auth: userToken, body: checkout(runId + '-stock') });
            assert.equal(rejected.status, 409);
            assert.equal(await db.collection('orders').countDocuments({ 'items.productId': product.id }), before);
            assert.equal((await db.collection('products').findOne({ id: product.id })).variants[0].stockQuantity, 0);
            await db.collection('products').updateOne({ id: product.id }, { $set: { 'variants.0.stockQuantity': 1 } });
            await patch(5101, { description: 'Restore fixture stock' });
        });
        await check('AI jobs stay pending without worker; worker resumes and completes them', async () => {
            stop('worker-1');
            try {
                const job = await api(5101, '/shop-products/update-ai', { method: 'POST', auth: ownerToken, body: { productIds: [product.id] } });
                jobId = job.id;
                await sleep(2200);
                assert.equal((await api(5102, '/shop-products/ai-jobs/' + jobId, { auth: ownerToken })).status, 'pending');
            } finally { restart('worker-1'); }
            let job;
            for (let i = 0; i < 30; i++) {
                job = await api(5101, '/shop-products/ai-jobs/' + jobId, { auth: ownerToken });
                if (job.status === 'completed' || job.status === 'failed') break;
                await sleep(1000);
            }
            assert.equal(job.status, 'completed'); assert.equal(job.processedCount, 1);
            const stored = await db.collection('products').findOne({ id: product.id });
            assert(stored.embedding.length > 0);
        });
        await check('Redis outage returns 503 without DB fallback and recovers shared invalidation', async () => {
            compose('stop', 'redis');
            try {
                await patch(5101, { description: 'Redis outage write' });
                for (const port of [5101, 5102]) {
                    const unavailable = await request(port, '/catalog/products/' + product.id);
                    assert.equal(unavailable.status, 503);
                    assert.equal(unavailable.retryAfter, '1');
                }
            } finally { compose('up', '-d', '--wait'); }
            await sleep(1200);
            await detail(5101);
            assert.equal((await detail(5102)).description, 'Redis outage write');
        });
        await check('Nginx fails over when API 1 stops and includes it after restart', async () => {
            stop('api-1');
            try {
                for (let i = 0; i < 10; i++) assert.equal((await request(5001, '/health')).instance, 'api-2');
                await detail(5001);
            } finally { restart('api-1'); }
            await sleep(4000);
            const ids = new Set();
            for (let i = 0; i < 16; i++) ids.add((await request(5001, '/health')).instance);
            assert.equal(ids.size, 2);
        });
        assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), views);
        fs.writeFileSync(path.join(root, 'work/distributed-http-validation.json'), JSON.stringify({
            at: new Date().toISOString(), checks, coordination, detailRequests: views, recordedViews: views,
            database: state.dbName, providerMode: 'Local provider fixtures only',
        }, null, 2));
        console.log(checks.length, 'distributed HTTP checks passed; views', views);
    } finally {
        compose('up', '-d', '--wait');
        if (product) {
            await patch(5102, { status: 'archived' });
            await db.collection('products').deleteOne({ id: product.id });
            await db.collection('shop_events').deleteMany({ productId: product.id });
            await db.collection('orders').deleteMany({ id: { $in: orderIds } });
            await db.collection('order_cost_snapshots').deleteMany({ orderId: { $in: orderIds } });
            await db.collection('checkout_batches').deleteMany({ idempotencyKey: { $in: ['-race-0', '-race-1', '-same', '-price', '-stock'].map(suffix => runId + suffix) } });
            if (jobId) await db.collection('ai_update_jobs').deleteOne({ id: jobId });
        }
    }
})().catch(error => { console.error(error.stack); process.exitCode = 1; }).finally(() => client.close());
