const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('../../miroir/work/e2e-runtime/node_modules/@playwright/test');
const root = path.resolve(__dirname, '..');
const checks = [];
let browser;
async function loginCase(status, message, abort = false) {
    const context = await browser.newContext();
    const page = await context.newPage(); const calls = [];
    await page.addInitScript(() => { localStorage.setItem('miroir_language', 'vi'); });
    await page.route('**/api/**/login', async route => {
        const request = route.request();
        const cors = { 'access-control-allow-origin': request.headers().origin || '*',
            'access-control-allow-methods': 'POST, OPTIONS', 'access-control-allow-headers': '*',
            'access-control-expose-headers': 'Retry-After', 'retry-after': '7' };
        if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
        calls.push(new URL(request.url()).pathname);
        if (abort) return route.abort('connectionrefused');
        return route.fulfill({ status, headers: cors, contentType: 'application/json',
            body: JSON.stringify({ success: false, message, code: status, result: null }) });
    });
    await page.goto('http://127.0.0.1:5175/login');
    await page.locator('input[type=email]:visible').first().fill('ui-rate@fixture.test');
    await page.locator('input[type=password]:visible').first().fill('Not-a-real-password');
    await page.locator('form button[type=submit]:visible').first().click();
    await page.getByText(abort ? 'Cannot connect to the server. Please try again shortly.' : message, { exact: false }).first().waitFor();
    if (status === 429) await page.getByText('7 seconds.', { exact: false }).first().waitFor();
    await page.waitForTimeout(250);
    assert.equal(calls.length, 1, 'A service/rate error must not probe the other roles');
    await context.close();
}
(async () => {
    browser = await chromium.launch({ channel: 'chrome', headless: true });
    for (const [status, message, abort] of [
        [429, 'Too many authentication attempts. Please try again later.', false],
        [503, 'Authentication is temporarily unavailable. Please try again shortly.', false],
        [0, '', true],
    ]) {
        await loginCase(status, message, abort);
        checks.push(`Login ${status || 'connection failure'} shows the correct message and stops role probes`);
        console.log('PASS', checks.at(-1));
    }
    const context = await browser.newContext(); const page = await context.newPage();
    await page.addInitScript(() => { localStorage.setItem('miroir_language', 'vi'); });
    await page.route('**/api/auth/password-reset/request', async route => {
        const cors = { 'access-control-allow-origin': route.request().headers().origin || '*',
            'access-control-allow-methods': 'POST, OPTIONS', 'access-control-allow-headers': '*',
            'access-control-expose-headers': 'Retry-After', 'retry-after': '10' };
        if (route.request().method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
        return route.fulfill({ status: 429, headers: cors, contentType: 'application/json',
            body: JSON.stringify({ success: false, message: 'Too many authentication attempts. Please try again later.', code: 429, result: null }) });
    });
    await page.goto('http://127.0.0.1:5175/login');
    await page.getByRole('button', { name: /Quên mật khẩu|Forgot password/i }).click();
    const dialog = page.getByRole('dialog');
    await dialog.locator('input[type=email]').fill('invalid');
    await dialog.getByRole('button', { name: 'Send verification code' }).click();
    await dialog.getByText('Enter a valid email address.', { exact: true }).waitFor();
    await dialog.locator('input[type=email]').fill('otp-ui@fixture.test');
    await dialog.getByRole('button', { name: 'Send verification code' }).click();
    await dialog.getByText('10 seconds.', { exact: false }).waitFor();
    assert(await dialog.locator('input[type=email]').isVisible());
    await context.close(); checks.push('OTP send 429 shows retry time without advancing the reset flow');
    console.log('PASS', checks.at(-1));
    fs.writeFileSync(path.join(root, 'work/auth-rate-validation/browser-validation.json'), JSON.stringify({
        at: new Date().toISOString(), checks, responseSource: 'browser route fixtures; no email/provider calls',
    }, null, 2));
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => { if (browser) await browser.close(); });
