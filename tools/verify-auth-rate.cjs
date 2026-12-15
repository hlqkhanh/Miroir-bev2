const fs = require('node:fs');
const path = require('node:path');
const cp = require('node:child_process');
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const { randomUUID } = require('node:crypto');
const root = path.resolve(__dirname, '..');
const directory = path.join(root, process.env.AUTH_VALIDATION_DIRECTORY || 'work/auth-rate-validation');
fs.mkdirSync(directory, { recursive: true });
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
const { MongoClient } = createRequire(path.resolve(root, '../miroir/backend/package.json'))('mongodb');
const compose = ['compose', '-f', path.join(directory, 'compose.json')];
const docker = (...args) => cp.execFileSync('docker', [...compose, ...args], { encoding: 'utf8', windowsHide: true, stdio: 'pipe' });
const prefix = 'miroir:auth:' + state.dbName + ':v1';
const runId = 'auth-rate-' + randomUUID();
const email = runId + '@fixture.test';
const password = 'Fixture-pass-123!';
const headers = { 'Content-Type': 'application/json', Origin: 'http://127.0.0.1:5175' };
const checks = [];
const observations = [];
let userId, db;
const client = new MongoClient(state.uri);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
function redis(...args) { return docker('exec', '-T', 'auth-redis', 'redis-cli', '--raw', ...args).trim(); }
function clearRate() {
    const keys = redis('--scan', '--pattern', prefix + '*').split('\n').filter(Boolean);
    if (keys.length) redis('UNLINK', ...keys);
}
async function post(port, route, body, extraHeaders = {}) {
    const response = await fetch(`http://127.0.0.1:${port}/api/${route}`, {
        method: 'POST', headers: { ...headers, ...extraHeaders }, body: JSON.stringify(body),
        signal: AbortSignal.timeout(15000),
    });
    const raw = await response.text(); let data;
    try { data = JSON.parse(raw); } catch { throw Error(`Non-JSON ${response.status} from ${route}`); }
    return { status: response.status, data, headers: Object.fromEntries(response.headers) };
}
async function check(name, action) {
    clearRate(); await action(); checks.push(name); console.log('PASS', name);
}
function rejected(response, source) {
    assert.equal(response.status, 429); assert.equal(response.data.success, false);
    assert.equal(response.data.code, 429); assert.equal(response.data.result, null);
    assert(Number(response.headers['retry-after']) >= 1);
    assert.equal(response.headers['access-control-allow-origin'], 'http://127.0.0.1:5175');
    assert(response.headers['access-control-expose-headers'].toLowerCase().includes('retry-after'));
    if (source) assert.equal(response.headers['x-instance-id'], source);
}
(async () => {
    await client.connect(); db = client.db(state.dbName);
    const config = docker('exec', '-T', 'gateway', 'nginx', '-T');
    assert(config.includes('limit_req_zone') && config.includes('api-1:5101'));
    await check('Valid customer register/login and JWT work across both APIs', async () => {
        const registered = await post(5201, 'user-auth/register', { email, name: 'Auth Rate Fixture', password });
        assert.equal(registered.status, 201); userId = registered.data.result.user.id;
        const login = await post(5202, 'user-auth/login', { email, password }); assert.equal(login.status, 200);
        const me = await fetch('http://127.0.0.1:5201/api/user-auth/me', { headers: { Authorization: 'Bearer ' + login.data.result.token } });
        assert.equal(me.status, 200);
    });
    await check('Concurrent case-insensitive email attempts share one quota across APIs', async () => {
        const responses = await Promise.all(Array.from({ length: 40 }, (_, i) => post(i % 2 ? 5201 : 5202,
            'user-auth/login', { email: i % 2 ? ' SHARED@FIXTURE.TEST ' : 'shared@fixture.test', password: 'wrong' })));
        assert.equal(responses.filter(r => r.status === 401).length, 15);
        assert.equal(responses.filter(r => r.status === 429).length, 25);
        responses.filter(r => r.status === 429).forEach(r => rejected(r));
        observations.push({ case: 'shared-email-40', admitted401: 15, rejected429: 25 });
    });
    await check('Admin/user/shop role rotation cannot bypass the login email quota', async () => {
        for (let i = 0; i < 15; i++) {
            const route = ['admin-auth/login', 'user-auth/login', 'shop-auth/login'][i % 3];
            assert.equal((await post(i % 2 ? 5201 : 5202, route, { email: 'role@fixture.test', password: 'wrong' })).status, 401);
        }
        rejected(await post(5202, 'user-auth/login', { email: 'role@fixture.test', password: 'wrong' }));
    });
    await check('Login admits 100 distinct emails across APIs without a global bucket', async () => {
        const responses = await Promise.all(Array.from({ length: 100 }, (_, i) => post(i % 2 ? 5201 : 5202,
            'auth/login', { email: 'unique-' + i + '@fixture.test', password: 'wrong', accountType: 'CUSTOMER' })));
        const ordinary = responses.filter(r => r.status === 401).length;
        assert.equal(ordinary, 100);
        assert.equal(redis('EXISTS', prefix + ':{login}:global'), '0');
        observations.push({ case: 'login-distinct-100', admitted401: ordinary, rejected429: 0 });
    });
    await check('Reset requests retain their global quota across distinct emails', async () => {
        const start = performance.now();
        const responses = await Promise.all(Array.from({ length: 40 }, (_, i) => post(i % 2 ? 5201 : 5202,
            'auth/password-reset/request', { email: 'reset-global-' + i + '@fixture.test', accountType: 'user' })));
        const ordinary = responses.filter(r => r.status === 200).length;
        assert(ordinary <= 5 + Math.ceil((performance.now() - start) / 1000 * 5));
        assert(responses.some(r => r.status === 429));
        assert(responses.every(r => r.status === 200 || r.status === 429));
        observations.push({ case: 'reset-global-40', allowed200: ordinary, rejected429: responses.length - ordinary });
    });
    await check('Reset send quota is shared and does not disclose account existence', async () => {
        for (let i = 0; i < 3; i++) {
            const r = await post(i % 2 ? 5201 : 5202, 'auth/password-reset/request', { email: 'unknown@fixture.test', accountType: 'user' });
            assert.equal(r.status, 200); assert.equal(r.data.result.cooldownSeconds, 60);
        }
        rejected(await post(5202, 'auth/password-reset/request', { email: ' UNKNOWN@fixture.test ', accountType: 'invalid' }));
        await sleep(400);
        assert.equal((await post(5201, 'auth/password-reset/request', { email: 'unknown@fixture.test', accountType: 'shop_owner' })).status, 200);
    });
    await check('OTP verify and confirm share the same attempt budget across APIs', async () => {
        for (let i = 0; i < 10; i++) {
            const r = await post(i % 2 ? 5201 : 5202, 'auth/password-reset/' + (i % 2 ? 'confirm' : 'verify'),
                { email: 'otp@fixture.test', accountType: 'user', otp: '000000', newPassword: password });
            assert.equal(r.status, 400);
        }
        rejected(await post(5202, 'auth/password-reset/confirm', { email: 'otp@fixture.test', otp: '123456', newPassword: password }));
    });
    await check('Complete OTP recovery retains cooldown, one-use code, and valid login', async () => {
        assert.equal((await post(5201, 'auth/password-reset/request', { email, accountType: 'user' })).status, 200);
        const firstMail = docker('exec', '-T', 'api-1', 'cat', '/tmp/auth-mailbox.json');
        const otp = JSON.parse(firstMail).otp;
        assert.equal((await post(5201, 'auth/password-reset/request', { email, accountType: 'user' })).status, 200);
        assert.equal(docker('exec', '-T', 'api-1', 'cat', '/tmp/auth-mailbox.json'), firstMail);
        assert.equal((await post(5202, 'auth/password-reset/verify', { email, otp })).status, 200);
        assert.equal((await post(5201, 'auth/password-reset/confirm', { email, otp, newPassword: password + 'new' })).status, 200);
        assert.equal((await post(5202, 'auth/password-reset/verify', { email, otp })).status, 400);
        assert.equal((await post(5201, 'user-auth/login', { email, password })).status, 401);
        assert.equal((await post(5202, 'user-auth/login', { email, password: password + 'new' })).status, 200);
    });
    await check('Auth Redis outage fails closed while catalog remains available; restart recovers', async () => {
        docker('stop', 'auth-redis');
        try {
            for (const port of [5201, 5202]) {
                const r = await post(port, 'user-auth/login', { email, password: password + 'new' });
                assert.equal(r.status, 503); assert.equal(r.headers['retry-after'], '1');
                assert.equal((await fetch(`http://127.0.0.1:${port}/api/catalog/products`)).status, 200);
            }
        } finally { docker('start', 'auth-redis'); }
        let recovered = false;
        for (let i = 0; i < 20; i++) {
            const r = await post(5201, 'user-auth/login', { email, password: password + 'new' });
            if (r.status === 200) { recovered = true; break; } await sleep(300);
        }
        assert(recovered);
    });
    await check('Redis counters have TTL and contain no raw email identities', async () => {
        assert.equal((await post(5201, 'user-auth/login', { email: 'ttl@fixture.test', password: 'wrong' })).status, 401);
        const keys = redis('--scan', '--pattern', prefix + '*').split('\n').filter(Boolean);
        assert(keys.length > 0);
        for (const key of keys) { assert(!key.includes('@')); assert(Number(redis('PTTL', key)) > 0); }
        assert.equal(redis('CONFIG', 'GET', 'maxmemory-policy').split('\n').at(-1), 'noeviction');
    });
    await check('Nginx rejects an IP burst despite forged forwarded headers, with JSON and Retry-After', async () => {
        const responses = await Promise.all(Array.from({ length: 200 }, (_, i) => post(5001, 'auth/login',
            { email: 'nginx-' + i + '@fixture.test', password: 'wrong', accountType: 'CUSTOMER' }, { 'X-Forwarded-For': '10.0.' + Math.floor(i / 255) + '.' + i % 255 })));
        const gatewayRejected = responses.filter(r => r.status === 429 && r.headers['x-instance-id'] === 'gateway');
        assert(gatewayRejected.length > 150); gatewayRejected.forEach(r => rejected(r, 'gateway'));
        assert(responses.every(r => r.status === 401 || r.status === 429));
        assert.equal(responses.filter(r => r.status === 429 && r.headers['x-instance-id'] !== 'gateway').length, 0);
        observations.push({ case: 'nginx-login-200', gatewayRejected: gatewayRejected.length,
            backendRejected: responses.filter(r => r.status === 429 && r.headers['x-instance-id'] !== 'gateway').length,
            admitted401: responses.filter(r => r.status === 401).length });
    });
    await check('Nginx reset-send IP policy rejects bursts without reaching email delivery', async () => {
        const responses = await Promise.all(Array.from({ length: 12 }, (_, i) => post(5001, 'auth/password-reset/request',
            { email: 'nginx-send-' + i + '@fixture.test', accountType: 'user' })));
        const rejectedRows = responses.filter(r => r.status === 429 && r.headers['x-instance-id'] === 'gateway');
        assert(rejectedRows.length >= 8); rejectedRows.forEach(r => rejected(r, 'gateway'));
    });
    await check('Nginx shares OTP verify/confirm IP budget; OPTIONS and catalog are unaffected', async () => {
        const responses = await Promise.all(Array.from({ length: 30 }, (_, i) => post(5001,
            'auth/password-reset/' + (i % 2 ? 'verify' : 'confirm'), { email: 'nginx-code-' + i + '@fixture.test', otp: '123456', newPassword: password })));
        assert(responses.some(r => r.status === 429 && r.headers['x-instance-id'] === 'gateway'));
        const preflight = await fetch('http://127.0.0.1:5001/api/user-auth/login', { method: 'OPTIONS', headers: {
            Origin: headers.Origin, 'Access-Control-Request-Method': 'POST', 'Access-Control-Request-Headers': 'content-type',
        } });
        assert.equal(preflight.status, 200);
        assert.equal((await fetch('http://127.0.0.1:5001/api/catalog/products')).status, 200);
    });
    console.log(checks.length + ' auth HTTP checks passed');
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => {
        try {
            docker('start', 'auth-redis'); clearRate();
            if (db && userId) await db.collection('users').deleteOne({ id: userId, email });
            if (db) await db.collection('password_reset_otps').deleteMany({ email });
            fs.writeFileSync(path.join(directory, 'http-validation.json'), JSON.stringify({
                at: new Date().toISOString(), checks, observations, status: process.exitCode ? 'failed' : 'passed',
                fixtureOnly: true, emailProvider: 'local mailbox', testUserRemoved: !!userId, testEmail: email,
            }, null, 2));
        } finally { await client.close(); }
    });
