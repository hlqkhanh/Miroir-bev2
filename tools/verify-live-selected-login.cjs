// Small smoke test with the existing demo account; never logs credentials or tokens.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const account = JSON.parse(fs.readFileSync(path.join(root, 'work/customer-demo-account.json')));
const checks = [];
async function login(port, body) {
    const response = await fetch(`http://127.0.0.1:${port}/api/auth/login`, {
        method: 'POST', headers: { 'Content-Type': 'application/json', Origin: 'http://127.0.0.1:5175' },
        body: JSON.stringify(body), signal: AbortSignal.timeout(15000),
    });
    return { status: response.status, data: await response.json() };
}
(async () => {
    for (const port of [5003, 5101, 5102]) {
        const response = await login(port, { email: account.email, password: account.password, accountType: 'CUSTOMER' });
        assert.equal(response.status, 200);
        const me = await fetch('http://127.0.0.1:5003/api/user-auth/me', {
            headers: { Authorization: 'Bearer ' + response.data.result.token },
        });
        assert.equal(me.status, 200);
        checks.push(`Common login ${port} and JWT via Nginx return 200`);
    }
    assert.equal((await login(5003, { email: account.email, password: 'deliberately-wrong', accountType: 'CUSTOMER' })).status, 401);
    checks.push('Wrong password remains 401');
    assert.equal((await login(5003, { email: account.email, password: account.password, accountType: 'ADMIN' })).status, 400);
    checks.push('Public ADMIN selection rejected with 400');
    const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
    assert.equal(runtime.gatewayPort, 5003); assert.equal(runtime.fixture, false); assert.equal(runtime.instances.length, 3);
    checks.push('Live topology remains two APIs and one worker on the original gateway');
    fs.writeFileSync(path.join(root, 'work/login-selected-validation/live-smoke.json'), JSON.stringify({
        at: new Date().toISOString(), checks, noDatabaseWrites: true, artifactSha256: runtime.artifactSha256,
    }, null, 2));
    checks.forEach(name => console.log('PASS', name));
})().catch(error => { console.error(error.stack); process.exitCode = 1; });
