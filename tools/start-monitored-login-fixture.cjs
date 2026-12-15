// Start only the isolated fixture. Never stop or rewrite the live runtime.
const fs = require('node:fs');
const cp = require('node:child_process');
const assert = require('node:assert/strict');
const live = JSON.parse(fs.readFileSync('work/distributed-processes.json'));
assert(!live.fixture && live.gatewayPort === 5003);
const file = 'work/login-repeat-isolated/compose.json';
const config = JSON.parse(fs.readFileSync(file));
assert.equal(config.name, 'miroir-login-repeat');
for (const id of ['api-1', 'api-2']) {
    assert(config.services[id].environment.MONGODB_URI.startsWith('mongodb://host.docker.internal:27029/'));
    // Only a placeholder is persisted, not the metrics credential.
    config.services[id].environment.MIROIR_METRICS_TOKEN = '${MIROIR_METRICS_TOKEN}';
}
fs.writeFileSync(file, JSON.stringify(config, null, 2));
const env = { ...process.env, MIROIR_METRICS_TOKEN: fs.readFileSync('monitoring/secrets/metrics_token', 'utf8').trim() };
cp.execFileSync('docker', ['start', 'miroir-ddd-tests-20261202'], { stdio: 'inherit', windowsHide: true });
cp.execFileSync('docker', ['compose', '-f', file, 'up', '-d'], { env, stdio: 'inherit', windowsHide: true });
const runtime = JSON.parse(fs.readFileSync('work/login-repeat-isolated/runtime.json'));
for (const instance of runtime.instances) {
    instance.container = cp.execFileSync('docker', ['compose', '-f', file, 'ps', '-q', instance.id], {
        env, encoding: 'utf8', windowsHide: true,
    }).trim();
}
fs.writeFileSync('work/login-repeat-isolated/runtime.json', JSON.stringify(runtime, null, 2));
const targetFile = 'monitoring/targets/api.json';
const original = fs.readFileSync(targetFile, 'utf8');
const groups = JSON.parse(original);
assert(!groups.some(group => group.targets.some(t => t.endsWith(':5201') || t.endsWith(':5202'))));
fs.writeFileSync('work/login-repeat-isolated/prometheus-targets.before.json', original);
groups.push({ targets: ['host.docker.internal:5201', 'host.docker.internal:5202'], labels: { test_run: 'concurrent_login_fixture' } });
fs.writeFileSync(targetFile, JSON.stringify(groups, null, 2));
(async () => {
    for (let i = 0; i < 60; i++) {
        try {
            const body = await (await fetch('http://127.0.0.1:9090/api/v1/targets')).json();
            const targets = body.data.activeTargets.filter(t => t.labels.job === 'miroir-api');
            if (['host.docker.internal:5201', 'host.docker.internal:5202'].every(id =>
                targets.some(t => t.labels.instance === id && t.health === 'up'))) {
                const response = await fetch('http://127.0.0.1:5001/api/health');
                if (response.status === 200) {
                    console.log('READY: fixture 5201/5202 monitored; live gateway 5003 untouched');
                    return;
                }
            }
        } catch {}
        await new Promise(resolve => setTimeout(resolve, 1000));
    }
    throw Error('Fixture metrics not ready');
})().catch(error => { console.error(error.message); process.exitCode = 1; });
