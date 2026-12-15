// Local fixture only. Creates its own product and cash orders; never contacts real providers.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const { execFileSync } = require('node:child_process');
const { randomUUID } = require('node:crypto');
const root = path.resolve(__dirname, '..');
const { MongoClient } = createRequire(path.resolve(root, '../miroir/backend/package.json'))('mongodb');
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.startsWith('miroir_') && state.dbName.endsWith('_java'));
const base = 'http://127.0.0.1:5001';
const metricsToken = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const client = new MongoClient(state.uri);
const results = [];
const runId = 'hot-cache-' + randomUUID();
const orderIds = [];
let db, product, ownerToken, userToken;
let detailRequests = 0;
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const compose = (...args) => execFileSync('docker', ['compose', '-f', path.join(root, 'cache/compose.yml'), ...args],
    { cwd: root, windowsHide: true, stdio: 'pipe', timeout: 30000 });

async function api(route, { method = 'GET', body, token, status = 200 } = {}) {
    const response = await fetch(base + '/api' + route, {
        method, headers: { ...(body ? { 'Content-Type': 'application/json' } : {}),
            ...(token ? { Authorization: 'Bearer ' + token } : {}) },
        ...(body ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(15000),
    });
    const value = await response.json();
    assert.equal(response.status, status, method + ' ' + route + ': ' + value.message);
    assert.equal(value.code, status);
    assert.equal(value.success, status < 400);
    return value.result;
}

async function detail() {
    const result = await api('/catalog/products/' + product.id);
    detailRequests++;
    return result;
}

async function stats() {
    const response = await fetch(base + '/actuator/prometheus', {
        headers: { Authorization: 'Bearer ' + metricsToken }, signal: AbortSignal.timeout(5000),
    });
    assert.equal(response.status, 200);
    const lines = (await response.text()).split('\n');
    const sum = (name, ...tags) => lines.filter(line => line.startsWith(name + '{') && tags.every(tag => line.includes(tag)))
        .reduce((total, line) => total + Number(line.split('}')[1].trim()), 0);
    return { hit: sum('miroir_catalog_product_cache_requests_total', 'result="hit"'),
        miss: sum('miroir_catalog_product_cache_requests_total', 'result="miss"'),
        coalesced: sum('miroir_catalog_product_cache_requests_total', 'result="coalesced"'),
        rejected: sum('miroir_catalog_product_cache_requests_total', 'result="not_admitted"'),
        redisErrors: sum('miroir_catalog_product_cache_requests_total', 'result="redis_error"'),
        productFinds: sum('mongodb_driver_commands_seconds_count', 'collection="products"', 'command="find"') };
}

async function check(name, action) {
    await action();
    results.push({ name, status: 'passed' });
    console.log('PASS', name);
}

async function update(body) {
    product = await api('/shop-products/' + product.id, { method: 'PUT', body, token: ownerToken });
}

async function warm() {
    for (let i = 0; i < 4; i++) await detail();
}

(async () => {
    // Refuse outage injection when the real application is listening on 5003.
    const listening = execFileSync('powershell.exe', ['-NoProfile', '-Command',
        '@(Get-NetTCPConnection -State Listen -LocalPort 5003 -ErrorAction SilentlyContinue).Count'],
        { windowsHide: true, encoding: 'utf8' }).trim();
    assert.equal(listening, '0', 'Run this fixture/outage test before starting the real backend.');
    await client.connect();
    db = client.db(state.dbName);
    ownerToken = (await api('/shop-auth/login', { method: 'POST', body: { email: state.accounts.owner, password: state.password } })).token;
    userToken = (await api('/user-auth/login', { method: 'POST', body: { email: state.accounts.customer, password: state.password } })).token;
    product = await api('/shop-products', { method: 'POST', token: ownerToken, status: 201, body: {
        shopId: 'e2e-shop', name: runId, category: 'Top', gender: 'unisex', description: 'Hot cache fixture',
        price: 210000, status: 'published', availability: 'in_stock', colors: ['White'], sizes: ['M'],
        variants: [{ id: runId + '-v', sku: runId, color: 'White', size: 'M', active: true, stockQuantity: 3, costPrice: 100000 }],
    } });
    try {
        await check('First two detail reads are not admitted; third read populates Redis', async () => {
            const before = await stats();
            const one = await detail();
            const two = await detail();
            const cold = await stats();
            assert.deepEqual(two, one);
            assert.equal(cold.hit - before.hit, 0);
            assert.equal(cold.rejected - before.rejected, 2);
            assert.equal(cold.productFinds - before.productFinds, 2);
            const three = await detail();
            const hot = await stats();
            assert.deepEqual(three, one);
            const four = await detail();
            const after = await stats();
            assert.deepEqual(four, one);
            assert.equal(after.hit - hot.hit, 1);
            assert.equal(after.productFinds, hot.productFinds);
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id, eventType: 'product_view' }), 4);
        });
        await check('Thirty concurrent detail requests each persist a complete view event', async () => {
            await update({ description: 'Concurrent reload' });
            const before = await stats();
            const initialViews = detailRequests;
            const responses = await Promise.all(Array.from({ length: 30 }, detail));
            responses.forEach(value => assert.deepEqual(value, responses[0]));
            const after = await stats();
            assert.equal(after.miss - before.miss, 1);
            assert.equal(detailRequests - initialViews, 30);
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id, eventType: 'product_view' }), detailRequests);
            const event = await db.collection('shop_events').findOne({ productId: product.id });
            assert.equal(event.shopId, product.shopId);
            assert.equal(event.metadata.source, 'catalog_product_detail');
            assert.equal(event.metadata.category, 'Top');
            assert.deepEqual(event.metadata.productColors, ['White']);
        });
        await check('Hot detail entries expire; successful mutations invalidate immediately', async () => {
            await detail();
            const before = await stats();
            await sleep(2400); // Isolated backend uses TTL 2s plus <10% jitter.
            await detail();
            assert((await stats()).miss > before.miss);
            await update({ price: 225000, description: 'Fresh after commit' });
            assert.equal((await detail()).price, 225000);
        });
        await check('Unpublished and missing products return 404 and add no view events', async () => {
            await update({ status: 'archived' });
            const count = await db.collection('shop_events').countDocuments({ productId: product.id });
            await api('/catalog/products/' + product.id, { status: 404 });
            await api('/catalog/products/missing-' + runId, { status: 404 });
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id }), count);
            await update({ status: 'published' });
        });
        await check('Checkout uses current DB price even when the detail cache is stale', async () => {
            await warm();
            const address = await db.collection('user_addresses').findOne({ userId: 'e2e-user-customer' });
            assert(address);
            await db.collection('products').updateOne({ id: product.id }, { $set: { price: 275000 } });
            assert.equal((await detail()).price, 225000, 'Fixture must contain a genuinely stale cached price');
            const orders = await api('/orders/checkout', { method: 'POST', token: userToken, status: 201, body: {
                idempotencyKey: runId + '-price', addressId: address.id, addressVersion: 'v2',
                paymentMethods: { [product.shopId]: 'cash' },
                buyNowItems: [{ productId: product.id, variantId: product.variants[0].id, quantity: 1 }],
            } });
            assert.equal(orders.length, 1);
            orderIds.push(orders[0].id);
            assert.equal(orders[0].items[0].unitPrice, 275000);
            await api('/orders/me/' + orders[0].id + '/cancel', { method: 'POST', token: userToken, body: { reason: 'Hot cache fixture cleanup' } });
        });
        await check('Checkout rejects DB out-of-stock even when cached detail shows stock', async () => {
            await warm();
            const address = await db.collection('user_addresses').findOne({ userId: 'e2e-user-customer' });
            await db.collection('products').updateOne({ id: product.id }, { $set: { 'variants.0.stockQuantity': 0 } });
            assert((await detail()).variants[0].stockQuantity > 0);
            const before = await db.collection('orders').countDocuments({ 'items.productId': product.id });
            await api('/orders/checkout', { method: 'POST', token: userToken, status: 409, body: {
                idempotencyKey: runId + '-stock', addressId: address.id, addressVersion: 'v2',
                buyNowItems: [{ productId: product.id, variantId: product.variants[0].id, quantity: 1 }],
            } });
            assert.equal(await db.collection('orders').countDocuments({ 'items.productId': product.id }), before);
            assert.equal((await db.collection('products').findOne({ id: product.id })).variants[0].stockQuantity, 0);
            await db.collection('products').updateOne({ id: product.id }, { $set: { 'variants.0.stockQuantity': 3 } });
            await update({ description: 'Restored stock fixture' });
        });
        await check('Redis outage still serves detail and records every successful view', async () => {
            compose('stop', 'redis');
            try {
                await update({ name: runId + '-outage' });
                assert.equal((await detail()).name, runId + '-outage');
                await api('/health');
                assert((await stats()).redisErrors > 0);
            } finally { compose('up', '-d', '--wait'); }
            await sleep(1200);
            assert.equal((await detail()).name, runId + '-outage');
            assert.equal(await db.collection('shop_events').countDocuments({ productId: product.id, eventType: 'product_view' }), detailRequests);
        });
        fs.writeFileSync(path.join(root, 'work/hot-product-cache-http.json'), JSON.stringify({
            at: new Date().toISOString(), database: state.dbName, detailRequests,
            recordedViews: await db.collection('shop_events').countDocuments({ productId: product.id, eventType: 'product_view' }), results,
        }, null, 2));
        console.log(results.length, 'hot-product HTTP checks passed; views:', detailRequests);
    } finally {
        compose('up', '-d', '--wait');
        if (product) {
            await update({ status: 'archived' });
            await db.collection('products').deleteOne({ id: product.id });
            await db.collection('shop_events').deleteMany({ productId: product.id });
            await db.collection('orders').deleteMany({ id: { $in: orderIds } });
            await db.collection('order_cost_snapshots').deleteMany({ orderId: { $in: orderIds } });
            await db.collection('notifications').deleteMany({ orderId: { $in: orderIds } });
            await db.collection('checkout_batches').deleteMany({ idempotencyKey: { $in: [runId + '-price', runId + '-stock'] } });
        }
    }
})().catch(error => { console.error(error.stack); process.exitCode = 1; }).finally(() => client.close());

