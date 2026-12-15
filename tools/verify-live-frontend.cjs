// Public UI and read-only API checks on the actual 5003 runtime; no checkout/provider calls.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium, expect } = require('../../miroir/work/e2e-runtime/node_modules/@playwright/test');

const root = path.resolve(__dirname, '..');
const output = path.join(root, 'work/monitoring-cutover-live-frontend');
const base = 'http://127.0.0.1:5175';
const checks = [];
const runtimeErrors = [];
const serverErrors = [];
const apiResponses = [];
let browser;
let page;

async function check(name, action) {
    await action();
    checks.push(name);
    console.log('PASS', name);
}

(async () => {
    fs.mkdirSync(output, { recursive: true });
    browser = await chromium.launch({ channel: 'chrome', headless: true });
    page = await browser.newPage({ viewport: { width: 1440, height: 1050 } });
    page.setDefaultTimeout(20000);
    page.on('pageerror', error => runtimeErrors.push(error.message));
    page.on('response', response => {
        const url = new URL(response.url());
        if (['localhost', '127.0.0.1'].includes(url.hostname) && url.port === '5003' && url.pathname.startsWith('/api/')) {
            apiResponses.push({ path: new URL(response.url()).pathname, status: response.status() });
            if (response.status() >= 500) serverErrors.push(response.status() + ' ' + response.url());
        }
    });
    await page.addInitScript(() => {
        localStorage.setItem('miroir_language', 'vi');
        localStorage.setItem('miroir_language_vi_default_v1', '1');
    });

    await check('Frontend renders real Atlas catalog through backend 5003', async () => {
        const response = page.waitForResponse(value => value.url().includes(':5003/api/catalog/products'));
        await page.goto(base + '/products');
        assert.equal((await response).status(), 200);
        await expect(page.locator('article').first()).toBeVisible();
        await page.screenshot({ path: path.join(output, 'catalog.png'), fullPage: true });
    });

    await check('Product detail renders the typed response from 5003', async () => {
        const catalog = await (await page.request.get('http://127.0.0.1:5003/api/catalog/products?limit=1')).json();
        const product = catalog.result.products[0];
        assert(product?.id);
        await page.goto(base + '/app/products/' + encodeURIComponent(product.id));
        await expect(page.getByRole('heading', { name: product.name, exact: true })).toBeVisible();
        await expect(page.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).first()).toBeVisible();
        await page.screenshot({ path: path.join(output, 'product-detail.png'), fullPage: true });
    });

    await check('Public shop opens and its API succeeds', async () => {
        const response = page.waitForResponse(value => value.url().includes(':5003/api/catalog/shops/'));
        await page.getByRole('link', { name: 'Xem shop', exact: true }).first().click();
        assert.equal((await response).status(), 200);
        await expect(page.locator('main')).toBeVisible();
    });

    await check('Back navigation returns to the product page', async () => {
        await page.goBack();
        await expect(page.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).first()).toBeVisible();
    });

    await check('Customer login form renders and protected checkout redirects to login', async () => {
        await page.goto(base + '/app/checkout');
        await expect(page).toHaveURL(/\/login/);
        await expect(page.locator('input[type=email]:visible')).toBeVisible();
        await expect(page.locator('input[type=password]:visible')).toBeVisible();
    });

    await check('Shop and admin login routes remain available', async () => {
        for (const route of ['/shop/login', '/admin/login']) {
            await page.goto(base + route);
            await expect(page.locator('input[type=email]:visible')).toBeVisible();
            await expect(page.locator('input[type=password]:visible')).toBeVisible();
        }
    });

    if (process.env.MIROIR_CHAT_DISABLED === 'true') {
        await check('Chat and Socket.IO are explicitly disabled through the gateway', async () => {
            assert.equal((await fetch('http://127.0.0.1:5003/socket.io/?EIO=4&transport=polling')).status, 503);
            await page.goto(base + '/app/messages');
            await expect(page.getByText('Nhắn tin đang tạm tắt.')).toBeVisible();
        });
    } else await check('Socket.IO on 5004 accepts the frontend origin', async () => {
        const response = await page.evaluate(async () => {
            const result = await fetch('http://127.0.0.1:5004/socket.io/?EIO=4&transport=polling');
            return { status: result.status, body: await result.text() };
        });
        assert.equal(response.status, 200);
        assert(response.body.startsWith('0{'));
    });

    await check('Mobile catalog renders without horizontal overflow', async () => {
        await page.setViewportSize({ width: 390, height: 844 });
        await page.goto(base + '/products');
        await expect(page.locator('article').first()).toBeVisible();
        assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));
        await page.screenshot({ path: path.join(output, 'mobile-catalog.png'), fullPage: true });
    });

    await check('No JavaScript runtime errors or backend HTTP 5xx during the live UI checks', async () => {
        assert.deepEqual(runtimeErrors, []);
        assert.deepEqual(serverErrors, []);
        assert(apiResponses.length > 0);
    });

    fs.writeFileSync(path.join(output, 'results.json'), JSON.stringify({
        at: new Date().toISOString(), checks, runtimeErrors, serverErrors, apiResponses,
        frontend: base, api: 'http://127.0.0.1:5003', noCheckoutOrPaidProviderCalls: true,
    }, null, 2));
    console.log(checks.length, 'live frontend checks passed');
})().catch(async error => {
    console.error(error.message);
    if (page) await page.screenshot({ path: path.join(output, 'failure.png') }).catch(() => {});
    process.exitCode = 1;
}).finally(async () => { if (browser) await browser.close(); });
