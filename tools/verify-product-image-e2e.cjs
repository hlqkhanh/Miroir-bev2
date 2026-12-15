// Isolated MongoDB, fake Gemini HTTP provider, real Spring worker and frontend.
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const { spawn } = require('node:child_process');
const { createRequire } = require('node:module');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const directory = path.join(root, 'work/product-image-validation');
const fixture = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(fixture.uri.startsWith('mongodb://127.0.0.1:27029/'));
const { MongoClient } = createRequire(path.resolve(root, '../miroir/backend/package.json'))('mongodb');
const { chromium } = require('../../miroir/work/e2e-runtime/node_modules/@playwright/test');
const client = new MongoClient(fixture.uri);
const database = 'miroir_image_e2e_' + Date.now() + '_java';
const password = 'Image-fixture-123!';
const checks = [], children = [];
let db, browser, provider;
let ownerToken, productId;
let analysisCalls = 0, embeddingCalls = 0, embeddingFailures = 1, multi = false;
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
function start(args, cwd, env, name) {
    const log = fs.openSync(path.join(directory, name + '.log'), 'w');
    const child = spawn(args[0], args.slice(1), { cwd, env: { ...process.env, ...env }, windowsHide: true, stdio: ['ignore', log, log] });
    children.push(child); return child;
}
async function waitFor(run, label) {
    for (let i = 0; i < 120; i++) {
        const value = await run().catch(() => false);
        if (value) return value;
        await sleep(250);
    }
    throw Error('Timed out: ' + label);
}
async function api(method, route, body, token = ownerToken) {
    const response = await fetch('http://127.0.0.1:5023/api/' + route, {
        method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
        ...(body !== undefined ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(15000),
    });
    return { status: response.status, body: await response.json() };
}
async function check(name, run) { await run(); checks.push(name); console.log('PASS', name); }
async function state() { return (await api('GET', `shop-products/${productId}/image-ai`)).body.result; }
async function ready() { return waitFor(async () => { const value = await state(); return value?.status === 'completed' ? value : false; }, 'image worker completion'); }
const image = fs.readFileSync(path.resolve(root, '../miroir/frontend-java/public/logo-web.png'));
(async () => {
    await client.connect(); db = client.db(database);
    provider = http.createServer(async (request, response) => {
        if (request.method === 'GET') {
            response.writeHead(200, { 'content-type': 'image/png' }); response.end(image); return;
        }
        let raw = ''; for await (const chunk of request) raw += chunk;
        const input = JSON.parse(raw);
        const isImage = !!input.content?.parts?.[0]?.inlineData;
        if (request.url.includes(':embedContent')) {
            if (isImage) {
                embeddingCalls++;
                assert(input.content.parts[0].inlineData.data.length > 10, 'Image embedding must contain bytes');
                assert.equal(input.outputDimensionality, 768);
                if (embeddingFailures-- > 0) { response.writeHead(503); response.end('{"error":{"message":"fixture outage"}}'); return; }
            }
            response.writeHead(200, { 'content-type': 'application/json' });
            response.end(JSON.stringify({ embedding: { values: Array.from({ length: input.outputDimensionality || 768 }, (_, i) => (i + 1) / 1000) } }));
            return;
        }
        analysisCalls++;
        assert(input.contents[0].parts[0].inlineData.data.length > 10);
        const attributes = { category: 'shirt', colors: ['white'], pattern: 'solid', visualDescription: 'Áo trắng dài tay.',
            styleTags: ['minimal'], occasionTags: ['office'], requiresProductSelection: multi };
        await sleep(350);
        response.writeHead(200, { 'content-type': 'application/json' });
        response.end(JSON.stringify({ candidates: [{ content: { parts: [{ text: JSON.stringify(attributes) }] } }] }));
    });
    await new Promise(resolve => provider.listen(5024, '127.0.0.1', resolve));
    start(['C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe', '-Xms64m', '-Xmx512m', '-jar',
        path.join(root, 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar')], root, {
        MONGODB_URI: fixture.uri, MONGODB_DB_NAME: database, MIROIR_PROFILE: 'test',
        JWT_SECRET: 'isolated-product-image-fixture-secret', PORT: '5023', MANAGEMENT_PORT: '5023',
        WORKERS_ENABLED: 'true', MIROIR_ROLE: 'api', CATALOG_JOBS_EXTERNAL: 'true', CATALOG_CACHE_ENABLED: 'false',
        CHAT_ENABLED: 'false', SOCKET_ENABLED: 'false', AUTH_RATE_LIMIT_ENABLED: 'false',
        PRODUCT_IMAGE_WORKER_INTERVAL_MS: '250', CATALOG_WORKER_INTERVAL_MS: '250',
        GEMINI_API_KEY: 'fixture-only', GEMINI_EMBEDDING_MIN_INTERVAL_MS: '0', GEMINI_EMBEDDING_RETRY_COUNT: '0',
        GEMINI_RETRY_COUNT: '0', GROQ_API_KEY: '', STYLIST_GENERATION_PROVIDER: 'gemini',
        MIROIR_TEST_GEMINI_URL: 'http://127.0.0.1:5024/v1beta', PRODUCT_IMAGE_AI_ENABLED: 'true',
        PRODUCT_IMAGE_RETRIEVAL_ENABLED: 'false', MONGO_INITIALIZE_INDEXES: 'false',
        COMMERCE_WORKER_INTERVAL_MS: '3600000', LOGGING_LEVEL_ORG_MONGODB_DRIVER: 'WARN',
    }, 'e2e-server');
    await waitFor(async () => (await fetch('http://127.0.0.1:5023/api/health')).status === 200, 'Spring startup');
    const registration = await api('POST', 'shop-auth/register', { email: 'owner@image-fixture.test', password, name: 'Image fixture' }, '');
    assert.equal(registration.status, 201);
    const ownerId = registration.body.result.owner.id;
    await db.collection('shop_owners').updateOne({ id: ownerId }, { $set: { status: 'active', subscription: {
        planCode: 'GROWTH', status: 'active', expiresAt: new Date(Date.now() + 86400000), suspendedAt: null,
    } } });
    const login = await api('POST', 'shop-auth/login', { email: 'owner@image-fixture.test', password }, '');
    assert.equal(login.status, 200); ownerToken = login.body.result.token;
    const shop = await api('POST', 'shops', { name: 'Image fixture shop', slug: 'image-fixture-shop', status: 'active' });
    assert.equal(shop.status, 201);
    const shopId = shop.body.result.id;
    await db.collection('shops').updateOne({ id: shopId }, { $set: { status: 'active' } });
    await check('Saving a product creates a durable image job without applying AI attributes', async () => {
        const result = await api('POST', 'shop-products', {
            shopId, name: 'Manual product name', category: 'shirt', price: 150000, gender: 'unisex', status: 'draft', availability: 'in_stock',
            description: 'Manual description', imageUrl: 'http://127.0.0.1:5024/image-a.png',
            variants: [{ sku: 'IMAGE-M', color: 'white', size: 'M', stockQuantity: 5, active: true }],
        });
        assert.equal(result.status, 201, JSON.stringify(result.body)); productId = result.body.result.id;
        assert.equal(result.body.result.description, 'Manual description');
        assert(!JSON.stringify(result.body).includes('imageEmbedding'));
        assert.equal(await db.collection('product_image_jobs').countDocuments({ productId }), 1);
    });
    await check('Independent embedding failure preserves completed analysis and retries only embedding', async () => {
        await waitFor(async () => { const value = await state(); return value?.analysisStatus === 'ready' && value.embeddingStatus === 'pending'; }, 'partial result');
        assert.equal(analysisCalls, 1); assert.equal(embeddingCalls, 1);
        await db.collection('product_image_jobs').updateOne({ productId }, { $set: { nextAttemptAt: new Date(0) } });
        const value = await ready(); assert.equal(value.embeddingStatus, 'ready');
        assert.equal(analysisCalls, 1); assert.equal(embeddingCalls, 2);
        const product = await db.collection('products').findOne({ id: productId });
        assert.equal(product.imageEmbedding.length, 768); assert.equal(product.description, 'Manual description');
    });
    await check('Ownership, stale product timestamps and forbidden fields are enforced', async () => {
        const value = await state();
        const stale = await api('POST', `shop-products/${productId}/image-ai/apply`, {
            imageVersion: value.imageVersion, expectedUpdatedAt: '2000-01-01T00:00:00Z', fields: ['description'],
        }); assert.equal(stale.status, 409);
        const product = (await api('GET', `shop-products/${productId}`)).body.result;
        assert.equal((await api('POST', `shop-products/${productId}/image-ai/apply`, {
            imageVersion: value.imageVersion, expectedUpdatedAt: product.updatedAt, fields: ['price'],
        })).status, 400);
        const other = await api('POST', 'shop-auth/register', { email: 'other@image-fixture.test', password, name: 'Other' }, '');
        await db.collection('shop_owners').updateOne({ id: other.body.result.owner.id }, { $set: { status: 'active' } });
        const otherLogin = await api('POST', 'shop-auth/login', { email: 'other@image-fixture.test', password }, '');
        assert.equal((await api('GET', `shop-products/${productId}/image-ai`, undefined, otherLogin.body.result.token)).status, 404);
    });
    const frontend = path.resolve(root, '../miroir/frontend-java');
    start([process.execPath, path.join(frontend, 'node_modules/vite/bin/vite.js'), '--host', '127.0.0.1', '--port', '5185'], frontend,
        { VITE_API_BASE_URL: 'http://127.0.0.1:5023/api', VITE_CHAT_ENABLED: 'false' }, 'e2e-frontend');
    await waitFor(async () => (await fetch('http://127.0.0.1:5185')).status === 200, 'Vite startup');
    await check('Real shop UI can edit and apply only selected suggestions without changing commercial data', async () => {
        browser = await chromium.launch({ channel: 'chrome', headless: true });
        const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } });
        await context.addInitScript(token => { localStorage.setItem('miroir_shop_owner_token', token); }, ownerToken);
        const page = await context.newPage();
        await page.goto(`http://127.0.0.1:5185/shop/products/${productId}`);
        const panel = page.getByTestId('product-image-ai');
        await panel.getByRole('textbox', { name: 'Mô tả nhìn thấy trong ảnh', exact: true }).fill('Mô tả đã được shop duyệt.');
        await panel.locator('label').filter({ hasText: 'Mô tả nhìn thấy trong ảnh' }).locator('input[type=checkbox]').check();
        const accepted = page.waitForResponse(response => response.url().endsWith('/image-ai/apply') && response.request().method() === 'POST');
        await panel.getByRole('button', { name: 'Áp dụng các trường đã chọn' }).click();
        assert.equal((await accepted).status(), 200);
        await panel.getByText('Đã duyệt và áp dụng gợi ý.').waitFor();
        const product = await db.collection('products').findOne({ id: productId });
        assert.equal(product.description, 'Mô tả đã được shop duyệt.'); assert.equal(product.price, 150000);
        assert.equal(product.name, 'Manual product name'); assert.equal(product.variants[0].stockQuantity, 5);
        await page.screenshot({ path: path.join(directory, 'shop-image-ai-approved.png'), fullPage: true });
        await context.close();
    });
    await check('An already reviewed job cannot be applied again; repeat enqueue reuses results', async () => {
        const value = await state(), before = analysisCalls;
        const product = (await api('GET', `shop-products/${productId}`)).body.result;
        assert.equal((await api('POST', `shop-products/${productId}/image-ai/apply`, {
            imageVersion: value.imageVersion, expectedUpdatedAt: product.updatedAt, fields: ['description'],
        })).status, 409);
        assert.equal((await api('POST', `shop-products/${productId}/image-ai`)).body.result.jobId, value.jobId);
        await sleep(400); assert.equal(analysisCalls, before);
    });
    await check('Changing the image invalidates old vectors and prevents stale suggestions being applied', async () => {
        const previous = await state();
        assert.equal((await api('PUT', `shop-products/${productId}`, { imageUrl: 'http://127.0.0.1:5024/image-b.png' })).status, 200);
        const current = await state(); assert.notEqual(current.imageVersion, previous.imageVersion);
        const product = (await api('GET', `shop-products/${productId}`)).body.result;
        assert.equal((await api('POST', `shop-products/${productId}/image-ai/apply`, {
            imageVersion: previous.imageVersion, expectedUpdatedAt: product.updatedAt, fields: ['description'],
        })).status, 409);
        await ready();
        assert.equal((await api('POST', `shop-products/${productId}/image-ai/dismiss`, { imageVersion: current.imageVersion })).status, 200);
    });
    await check('Ambiguous multi-garment images require selection and are excluded from image retrieval', async () => {
        multi = true;
        assert.equal((await api('PUT', `shop-products/${productId}`, { imageUrl: 'http://127.0.0.1:5024/image-c.png' })).status, 200);
        const value = await ready(); assert.equal(value.suggestions.requiresProductSelection, true);
        const stored = await db.collection('products').findOne({ id: productId });
        assert.equal(stored.imageEmbeddingUsable, false);
        const product = (await api('GET', `shop-products/${productId}`)).body.result;
        assert.equal((await api('POST', `shop-products/${productId}/image-ai/apply`, {
            imageVersion: value.imageVersion, expectedUpdatedAt: product.updatedAt, fields: ['description'],
        })).status, 400);
    });
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => {
        if (browser) await browser.close();
        for (const child of children.reverse()) child.kill();
        if (provider) await new Promise(resolve => provider.close(resolve));
        if (db) await db.dropDatabase();
        await client.close();
        fs.writeFileSync(path.join(directory, 'e2e.json'), JSON.stringify({
            at: new Date().toISOString(), status: process.exitCode ? 'failed' : 'passed', checks,
            fixtureOnly: true, fixtureDatabaseRemoved: !!db, analysisCalls, embeddingCalls,
            realProviderCalls: false, ports: [5023, 5024, 5185],
        }, null, 2));
    });
