// Fixture-only topology and failover checks. No account/provider/database writes.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const root = path.resolve(__dirname, '..');
const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
assert(runtime.fixture && runtime.dockerApi && runtime.gatewayPort === 5001);
const args = ['compose', ...runtime.composeFiles.flatMap(file => ['-f', file])];
const docker = (...extra) => execFileSync('docker', [...args, ...extra], {
    cwd: root, encoding: 'utf8', windowsHide: true, stdio: 'pipe', timeout: 60000,
});
const checks = [];
const failoverRequests = [];
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
async function check(name, action) {
    await action(); checks.push(name); console.log('PASS', name);
}
async function health(port) {
    // A dead upstream can consume the full configured 5s connect timeout
    // before Nginx tries the surviving API. Keep the probe deadline above it.
    return fetch(`http://127.0.0.1:${port}/api/health`, { signal: AbortSignal.timeout(15000) });
}
let stopped = false;
(async () => {
    await check('Gateway and APIs share one bridge; no Windows hop in upstream config', async () => {
        const ids = ['gateway', 'api-1', 'api-2'].map(service => docker('ps', '-q', service).trim());
        const networks = ids.map(id => JSON.parse(execFileSync('docker', ['inspect', '--format',
            '{{json .NetworkSettings.Networks}}', id], { encoding: 'utf8', windowsHide: true })));
        const common = Object.keys(networks[0]).filter(name => networks.every(network => network[name]));
        assert.equal(common.length, 1);
        const config = docker('exec', '-T', 'gateway', 'nginx', '-T');
        assert(config.includes('api-1:5101') && config.includes('api-2:5102'));
        assert(!config.includes('host.docker.internal:510'));
        assert(config.includes('proxy_connect_timeout 5s;'));
        assert.equal((config.match(/max_fails=3/g) || []).length, 2);
        fs.writeFileSync(path.join(root, 'work/docker-api-network-evidence.json'), JSON.stringify({
            at: new Date().toISOString(), commonNetwork: common[0], ids, networks,
        }, null, 2));
    });
    await check('Both container JAR hashes and Java versions match the control', async () => {
        for (const api of ['api-1', 'api-2']) {
            assert.equal(docker('exec', '-T', api, 'sha256sum', '/app/miroir.jar').split(' ')[0], runtime.artifactSha256.toLowerCase());
            const text = docker('exec', '-T', api, 'sh', '-c', 'java -version 2>&1');
            assert(text.includes('21.0.12.1'));
        }
    });
    await check('Round robin reaches both APIs and never the worker', async () => {
        const instances = new Set();
        for (let i = 0; i < 20; i++) {
            const response = await health(5001);
            assert.equal(response.status, 200); instances.add(response.headers.get('x-instance-id'));
            await response.text();
        }
        assert.deepEqual([...instances].sort(), ['api-1', 'api-2']);
    });
    await check('Container catalog works and authentication errors retain the API contract', async () => {
        for (const port of [5001, 5101, 5102]) {
            const catalog = await fetch(`http://127.0.0.1:${port}/api/catalog/products`, { signal: AbortSignal.timeout(15000) });
            assert.equal(catalog.status, 200); assert.equal((await catalog.json()).success, true);
            const me = await fetch(`http://127.0.0.1:${port}/api/user-auth/me`);
            assert.equal(me.status, 401); assert.equal((await me.json()).success, false);
        }
    });
    await check('Stopping API 1 leaves API 2 available through Nginx', async () => {
        docker('stop', 'api-1'); stopped = true;
        await sleep(3500);
        let success = 0;
        for (let i = 0; i < 12; i++) {
            const started = performance.now();
            const response = await health(5001);
            assert.equal(response.status, 200);
            assert.equal(response.headers.get('x-instance-id'), 'api-2');
            await response.text(); success++;
            failoverRequests.push({ status: response.status, instance: response.headers.get('x-instance-id'), ms: performance.now() - started });
        }
        assert.equal(success, 12);
    });
    docker('start', 'api-1'); stopped = false;
    await check('API 1 restarts and rejoins round robin', async () => {
        let ready = false;
        for (let i = 0; i < 60; i++) {
            try { const r = await health(5101); await r.text(); if (r.status === 200) { ready = true; break; } } catch {}
            await sleep(500);
        }
        assert(ready); await sleep(3500);
        const ids = new Set();
        for (let i = 0; i < 12; i++) {
            const response = await health(5001);
            assert.equal(response.status, 200); ids.add(response.headers.get('x-instance-id')); await response.text();
        }
        assert.deepEqual([...ids].sort(), ['api-1', 'api-2']);
    });
    fs.writeFileSync(path.join(root, 'work/docker-api-topology-validation.json'), JSON.stringify({
        at: new Date().toISOString(), checks, failoverRequests, noDatabaseWrites: true,
    }, null, 2));
})().catch(error => { console.error(error.stack); process.exitCode = 1; })
    .finally(() => { if (stopped) docker('start', 'api-1'); });
