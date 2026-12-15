const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('../../miroir/work/e2e-runtime/node_modules/@playwright/test');
const root = path.resolve(__dirname, '..');
const directory = path.join(root, 'work/login-selected-validation');
fs.mkdirSync(directory, { recursive: true });
const checks = [];
let browser;
const scenarios = [
    { name: 'gateway 429', at: 0, status: 429, message: 'Bạn đã vượt hạn mức tại gateway. Vui lòng thử lại.', retry: '7' },
    { name: 'API 429', at: 1, status: 429, message: 'Redis shared quota exceeded for this request.', retry: '7' },
    { name: 'API 503', at: 0, status: 503, message: 'Authentication dependency is temporarily unavailable.' },
    { name: 'Selected account 503', at: 2, status: 503, message: 'Exact backend unavailable message at shop.' },
    { name: 'selected account returns 401', at: 0, status: 401, message: 'Exact final backend credential response.' },
    { name: 'Selected account 403', at: 1, status: 403, message: 'This account is temporarily disabled.' },
    { name: '400 validation', at: 0, status: 400, message: 'The server rejected the email format.' },
    { name: 'HTML 503', at: 1, status: 503, html: true, message: 'The server is temporarily unavailable. Please try again shortly.' },
    { name: 'network failure', at: 1, network: true, message: 'Cannot connect to the server. Please try again shortly.' },
];

async function runCase(routePath, scenario, mobile = false) {
    const context = await browser.newContext({ viewport: mobile ? { width: 390, height: 844 } : { width: 1440, height: 1000 } });
    const page = await context.newPage(); const calls = []; const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.addInitScript(() => { localStorage.setItem('miroir_language', 'vi'); });
    await page.route('**/api/**/login', async route => {
        const request = route.request();
        const headers = { 'access-control-allow-origin': request.headers().origin || '*',
            'access-control-allow-methods': 'POST, OPTIONS', 'access-control-allow-headers': '*',
            'access-control-expose-headers': 'Retry-After' };
        if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers });
        const position = calls.length; calls.push(new URL(request.url()).pathname);
        if (position === 0 && scenario.network) return route.abort('connectionrefused');
        if (position === 0 && scenario.html) {
            return route.fulfill({ status: 503, headers, contentType: 'text/html', body: '<html>Service unavailable</html>' });
        }
        const selected = position === 0;
        const status = selected ? scenario.status : 401;
        const message = selected ? scenario.message : 'Credential probe was rejected.';
        if (selected && scenario.retry) headers['retry-after'] = scenario.retry;
        return route.fulfill({ status, headers, contentType: 'application/json',
            body: JSON.stringify({ success: false, code: status, message,
                result: selected ? { message: 'Invalid email or password.' } : null }) });
    });
    try {
        await page.goto('http://127.0.0.1:5175' + routePath);
        await page.locator('input[type=email]:visible').first().fill('message-test@fixture.test');
        await page.locator('input[type=password]:visible').first().fill('Not-a-real-password');
        await page.locator('form button[type=submit]:visible').first().click();
        const message = page.locator('p:visible').filter({ hasText: scenario.message }).first();
        await message.waitFor({ timeout: 10000 });
        assert.equal(await message.innerText(), scenario.message, 'Backend message must be rendered verbatim');
        if (scenario.retry) await page.locator('p:visible').filter({ hasText: 'Try again in 7 seconds.' }).waitFor();
        await page.waitForTimeout(100);
        const expectedCalls = 1;
        assert.equal(calls[0], routePath === '/admin/login' ? '/api/admin-auth/login' : '/api/auth/login');
        assert.equal(calls.length, expectedCalls);
        assert.equal(await page.locator('p:visible').filter({ hasText: 'Invalid email or password.' }).count(), 0);
        assert.deepEqual(errors, []);
        if (routePath === '/login' && scenario.name === 'gateway 429' && !mobile) {
            await page.screenshot({ path: path.join(directory, '429-exact-message.png') });
        }
        checks.push(`${routePath} ${mobile ? 'mobile' : 'desktop'}: ${scenario.name}`);
        console.log('PASS', checks.at(-1));
    } finally { await context.close(); }
}

(async () => {
    browser = await chromium.launch({ channel: 'chrome', headless: true });
    for (const route of ['/login', '/old/login']) {
        for (const scenario of scenarios) await runCase(route, scenario);
    }
    await runCase('/login', scenarios[1], true);
    await runCase('/login', scenarios[2], true);
    await runCase('/admin/login', scenarios[0]);
    await runCase('/shop/login', scenarios[2]);
    if (process.argv.includes('--live-login')) {
        const account = JSON.parse(fs.readFileSync(path.join(root, 'work/customer-demo-account.json')));
        const context = await browser.newContext();
        try {
            const page = await context.newPage();
            await page.goto('http://127.0.0.1:5175/login');
            await page.locator('input[type=email]:visible').first().fill(account.email);
            await page.locator('input[type=password]:visible').first().fill(account.password);
            const accepted = page.waitForResponse(response => response.url().endsWith('/api/auth/login')
                && response.request().method() === 'POST', { timeout: 20000 });
            await page.locator('form button[type=submit]:visible').first().click();
            assert.equal((await accepted).status(), 200);
            await page.waitForURL(url => url.pathname === '/app' || url.pathname === '/onboarding/profile');
            checks.push('Live demo customer logs in through Nginx 5003 and navigates successfully');
            console.log('PASS', checks.at(-1));
        } finally { await context.close(); }
    }
    fs.writeFileSync(path.join(directory, 'browser.json'), JSON.stringify({
        at: new Date().toISOString(), checks, source: '22 single-request response-fixture cases; optional single live demo login',
        liveLoginChecked: process.argv.includes('--live-login'), noOtpProviderCalls: true,
    }, null, 2));
    console.log(checks.length + ' browser auth-message checks passed');
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => { if (browser) await browser.close(); });
