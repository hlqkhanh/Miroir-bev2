// Writes only randomly named accounts to the guarded local MongoDB fixture.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { randomUUID } = require('node:crypto');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const directory = path.join(root, 'work/login-selected-validation');
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
const { MongoClient } = createRequire(path.resolve(root, '../miroir/backend/package.json'))('mongodb');
const client = new MongoClient(state.uri);
const email = `selected-login-${randomUUID()}@fixture.test`;
const password = 'Customer-fixture-pass-123!';
const ownerPassword = 'Owner-fixture-pass-123!';
const checks = [];
let db, userId, ownerId;
async function post(port, route, body) {
    const response = await fetch(`http://127.0.0.1:${port}/api/${route}`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body), signal: AbortSignal.timeout(15000),
    });
    return { status: response.status, data: await response.json(), headers: response.headers };
}
async function check(name, action) {
    await action(); checks.push(name); console.log('PASS', name);
}
(async () => {
    await client.connect(); db = client.db(state.dbName);
    const user = await post(5201, 'user-auth/register', { email, password, name: 'Selected customer fixture' });
    assert.equal(user.status, 201); userId = user.data.result.user.id;
    const owner = await post(5202, 'shop-auth/register', { email, password: ownerPassword, name: 'Selected owner fixture' });
    assert.equal(owner.status, 201); ownerId = owner.data.result.owner.id;
    const credentials = { email, password };
    await check('Pending owner remains 403 on the common login endpoint', async () => {
        assert.equal((await post(5201, 'auth/login', {
            email, password: ownerPassword, accountType: 'SHOP_OWNER',
        })).status, 403);
    });
    const activated = await db.collection('shop_owners').updateOne({ id: ownerId, email }, { $set: { status: 'active' } });
    assert.equal(activated.matchedCount, 1);
    await check('Same email selects the requested account with independent passwords', async () => {
        const customer = await post(5201, 'auth/login', {
            ...credentials, email: ' ' + email.toUpperCase() + ' ', accountType: 'CUSTOMER',
        });
        const shop = await post(5202, 'auth/login', { email, password: ownerPassword, accountType: 'SHOP_OWNER' });
        assert.equal(customer.status, 200); assert.equal(shop.status, 200);
        assert.equal(customer.data.result.user.id, userId);
        assert.equal(shop.data.result.owner.id, ownerId);
        const requests = [
            [5202, 'user-auth/me', customer.data.result.token, 200],
            [5201, 'shops/me', shop.data.result.token, 200],
            [5201, 'admin-auth/me', shop.data.result.token, 401],
            [5202, 'shops/me', customer.data.result.token, 403],
        ];
        for (const [port, route, token, status] of requests) {
            const response = await fetch(`http://127.0.0.1:${port}/api/${route}`, {
                headers: { Authorization: 'Bearer ' + token },
            });
            if (status === 403) assert([401, 403].includes(response.status), route);
            else assert.equal(response.status, status, route);
        }
    });
    await check('Wrong account selection returns 401 without falling back to another account', async () => {
        assert.equal((await post(5201, 'auth/login', { ...credentials, accountType: 'SHOP_OWNER' })).status, 401);
        assert.equal((await post(5202, 'auth/login', { email, password: ownerPassword, accountType: 'CUSTOMER' })).status, 401);
    });
    await check('Identical email and password still resolve to the selected account', async () => {
        const customer = await db.collection('users').findOne({ id: userId, email });
        assert(customer.passwordHash);
        await db.collection('shop_owners').updateOne({ id: ownerId, email }, { $set: { passwordHash: customer.passwordHash } });
        const selectedUser = await post(5201, 'auth/login', { ...credentials, accountType: 'CUSTOMER' });
        const selectedShop = await post(5202, 'auth/login', { ...credentials, accountType: 'SHOP_OWNER' });
        assert.equal(selectedUser.status, 200); assert.equal(selectedShop.status, 200);
        assert.equal(selectedUser.data.result.user.id, userId);
        assert.equal(selectedShop.data.result.owner.id, ownerId);
    });
    await check('Missing, null, numeric, unknown and ADMIN account types return 400', async () => {
        for (const accountType of [undefined, null, 'ADMIN', 'user', 1]) {
            assert.equal((await post(5201, 'auth/login', { ...credentials, accountType })).status, 400);
        }
    });
    await check('Public selection and legacy login share the same email quota across both APIs', async () => {
        const quotaEmail = `quota-${randomUUID()}@fixture.test`;
        for (let i = 0; i < 15; i++) {
            const response = await post(i % 2 ? 5201 : 5202, 'auth/login', {
                email: quotaEmail, password: 'wrong', accountType: i % 2 ? 'CUSTOMER' : 'SHOP_OWNER',
            });
            assert.equal(response.status, 401);
        }
        const rejected = await post(5202, 'user-auth/login', { email: quotaEmail, password: 'wrong' });
        assert.equal(rejected.status, 429);
        assert(Number(rejected.headers.get('retry-after')) > 0);
    });
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(async () => {
        let removed = 0;
        if (db && userId) removed += (await db.collection('users').deleteOne({ id: userId, email })).deletedCount;
        if (db && ownerId) removed += (await db.collection('shop_owners').deleteOne({ id: ownerId, email })).deletedCount;
        fs.writeFileSync(path.join(directory, 'selected-http.json'), JSON.stringify({
            at: new Date().toISOString(), status: process.exitCode ? 'failed' : 'passed',
            checks, fixtureOnly: true, accountsRemoved: removed,
        }, null, 2));
        await client.close();
    });
