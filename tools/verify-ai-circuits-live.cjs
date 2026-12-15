// Read-only monitoring checks plus one login using the existing demo customer.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const directory = process.env.MIROIR_CIRCUIT_REPORT_DIR || path.join(root, 'work/ai-circuit-validation');
fs.mkdirSync(directory, { recursive: true });
const token = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const grafanaPassword = fs.readFileSync(path.join(root, 'monitoring/secrets/grafana_admin_password'), 'utf8').trim();
const operations = ['gemini_generation', 'gemini_embedding', 'gemini_image_analysis', 'gemini_image_embedding', 'piapi_create', 'piapi_status'];
const checks = [];
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
async function check(name, run) {
    await run(); checks.push(name); console.log('PASS', name);
}
async function query(expression) {
    const response = await fetch('http://127.0.0.1:9090/api/v1/query?query=' + encodeURIComponent(expression));
    const body = await response.json(); assert.equal(body.status, 'success'); return body.data.result;
}
(async () => {
    await check('All six circuits export protected metrics in each API and worker', async () => {
        for (const port of [5101, 5102, 5103]) {
            const response = await fetch(`http://127.0.0.1:${port}/actuator/prometheus`, {
                headers: { Authorization: 'Bearer ' + token }, signal: AbortSignal.timeout(5000),
            });
            assert.equal(response.status, 200);
            const text = await response.text();
            const lines = text.split('\n').filter(line => line.startsWith('resilience4j_circuitbreaker_state{'));
            for (const operation of operations) {
                assert(lines.some(line => line.includes(`name="${operation}"`)), `${port} ${operation}`);
            }
            assert(!text.includes(token)); assert(!text.includes('mongodb+srv://'));
            fs.writeFileSync(path.join(directory, `circuit-states-${port}.txt`), lines.join('\n') + '\n');
        }
    });
    await check('Unauthenticated metrics remain denied and gateway management paths remain hidden', async () => {
        assert.equal((await fetch('http://127.0.0.1:5101/actuator/prometheus')).status, 403);
        assert.equal((await fetch('http://127.0.0.1:5003/actuator/prometheus')).status, 404);
    });
    await check('Prometheus stores separate circuit series for the original two API targets', async () => {
        for (let attempt = 0; attempt < 30; attempt++) {
            const rows = await query('resilience4j_circuitbreaker_state{job="miroir-api",state="closed"}');
            const ready = ['host.docker.internal:5101', 'host.docker.internal:5102'].every(instance =>
                operations.every(operation => rows.some(row => row.metric.instance === instance && row.metric.name === operation)));
            if (ready) return;
            await sleep(1000);
        }
        throw Error('Missing per-instance circuit metrics');
    });
    await check('AI dashboard is provisioned and every circuit PromQL expression parses', async () => {
        const headers = { Authorization: 'Basic ' + Buffer.from('admin:' + grafanaPassword).toString('base64') };
        let dashboard;
        for (let attempt = 0; attempt < 15; attempt++) {
            const response = await fetch('http://127.0.0.1:3000/api/dashboards/uid/miroir-ai-circuits', { headers });
            if (response.status === 200) { dashboard = (await response.json()).dashboard; break; }
            await sleep(2000);
        }
        assert(dashboard); assert.equal(dashboard.uid, 'miroir-ai-circuits');
        for (const panel of dashboard.panels) for (const target of panel.targets || []) {
            await query(target.expr.replaceAll('$__rate_interval', '1m'));
        }
    });
    await check('Catalog and common customer login still work through Nginx', async () => {
        assert.equal((await fetch('http://127.0.0.1:5003/api/catalog/products')).status, 200);
        const account = JSON.parse(fs.readFileSync(path.join(root, 'work/customer-demo-account.json')));
        const response = await fetch('http://127.0.0.1:5003/api/auth/login', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ email: account.email, password: account.password, accountType: 'CUSTOMER' }),
        });
        assert.equal(response.status, 200);
        const body = await response.json();
        assert.equal((await fetch('http://127.0.0.1:5003/api/user-auth/me', {
            headers: { Authorization: 'Bearer ' + body.result.token },
        })).status, 200);
    });
    const runtime = JSON.parse(fs.readFileSync(path.join(root, 'work/distributed-processes.json')));
    assert.equal(runtime.fixture, false); assert.equal(runtime.instances.length, 3);
    fs.writeFileSync(path.join(directory, 'live-circuits.json'), JSON.stringify({
        at: new Date().toISOString(), checks, status: 'passed', artifactSha256: runtime.artifactSha256,
        forcedLiveOutages: false, paidProviderCallsTriggeredByTests: false,
    }, null, 2));
})().catch(error => { console.error(error.stack); process.exitCode = 1; });
