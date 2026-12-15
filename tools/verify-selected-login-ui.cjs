const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('../../miroir/work/e2e-runtime/node_modules/@playwright/test');
const directory = path.resolve(__dirname, '../work/login-selected-validation');
const checks = [];
let browser;
async function run(routePath, role, mobile) {
    const context = await browser.newContext({ viewport: mobile ? { width: 390, height: 844 } : { width: 1440, height: 1000 } });
    const page = await context.newPage();
    const calls = [], errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.addInitScript(() => { localStorage.setItem('miroir_language', 'vi'); });
    await page.route('**/api/**', async route => {
        const request = route.request();
        if (new URL(request.url()).port === '5175') return route.continue();
        if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: {
            'access-control-allow-origin': '*', 'access-control-allow-methods': '*', 'access-control-allow-headers': '*',
        } });
        if (new URL(request.url()).pathname.endsWith('/login')) {
            calls.push({ path: new URL(request.url()).pathname, input: request.postDataJSON() });
            const result = role === 'admin'
                ? { token: 'fixture-admin-token', admin: { id: 'fixture-admin', status: 'active' } }
                : role === 'shop'
                ? { token: 'fixture-shop-token', owner: { id: 'fixture-owner', status: 'active' } }
                : { token: 'fixture-user-token', user: { id: 'fixture-user', profileCompleted: true } };
            return route.fulfill({ status: 200, headers: { 'access-control-allow-origin': '*' },
                contentType: 'application/json', body: JSON.stringify({ success: true, code: 200, message: 'success', result }) });
        }
        return route.fulfill({ status: 200, headers: { 'access-control-allow-origin': '*' },
            contentType: 'application/json', body: JSON.stringify({ success: true, code: 200, message: 'success', result: [] }) });
    });
    // Check navigation without running dashboard APIs against response fixtures.
    await page.route('**/src/pages/UserAppPage.jsx*', route => route.fulfill({ contentType: 'application/javascript', body: 'export default function Page(){ return null; }' }));
    await page.route('**/src/pages/AdminDashboardPage.jsx*', route => route.fulfill({ contentType: 'application/javascript', body: 'export default function Page(){ return null; }' }));
    try {
        await page.goto('http://127.0.0.1:5175' + routePath);
        if (role === 'shop' && routePath !== '/shop/login') {
            await page.getByRole('button', { name: /Chủ Shop|Shop Owner/i }).filter({ visible: true }).first().click();
        }
        await page.locator('input[type=email]:visible').first().fill('shared-email@fixture.test');
        await page.locator('input[type=password]:visible').first().fill('fixture-pass');
        const endpoint = role === 'admin' ? '/api/admin-auth/login' : '/api/auth/login';
        const accepted = page.waitForResponse(response => response.url().endsWith(endpoint) && response.request().method() === 'POST');
        await page.locator('form button[type=submit]:visible').first().click();
        await accepted;
        const tokenKey = role === 'admin' ? 'miroir_admin_token' : role === 'shop' ? 'miroir_shop_owner_token' : 'miroir_user_token';
        await page.waitForFunction(key => !!localStorage.getItem(key), tokenKey);
        assert.equal(calls.length, 1);
        assert.equal(calls[0].path, endpoint);
        assert.equal(calls[0].input.accountType, role === 'admin' ? undefined : role === 'shop' ? 'SHOP_OWNER' : 'CUSTOMER');
        if (role !== 'admin') assert.equal(await page.evaluate(() => localStorage.getItem('miroir_admin_token')), null);
        assert.equal(await page.evaluate(key => localStorage.getItem(key), role === 'shop' ? 'miroir_user_token' : 'miroir_shop_owner_token'), null);
        checks.push(`${routePath} ${mobile ? 'mobile' : 'desktop'} ${role}: one POST, explicit account type and correct token`);
        console.log('PASS', checks.at(-1));
        if (routePath === '/login' && !mobile && role === 'user') {
            // Capture form in a fresh context in the separate error-message suite.
        }
    } finally { await context.close(); }
}
(async () => {
    browser = await chromium.launch({ channel: 'chrome', headless: true });
    for (const route of ['/login', '/old/login']) {
        for (const role of ['user', 'shop']) await run(route, role, false);
    }
    await run('/login', 'user', true);
    await run('/login', 'shop', true);
    await run('/shop/login', 'shop', false);
    await run('/admin/login', 'admin', false);
    fs.writeFileSync(path.join(directory, 'selected-browser.json'), JSON.stringify({
        at: new Date().toISOString(), checks, responseFixtures: true,
    }, null, 2));
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => { if (browser) await browser.close(); });
