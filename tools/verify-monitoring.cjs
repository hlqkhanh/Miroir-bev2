// Read-only checks against the explicitly configured local monitoring runtime.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

const root = path.resolve(__dirname, '..');
const token = fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim();
const password = fs.readFileSync(path.join(root, 'monitoring/secrets/grafana_admin_password'), 'utf8').trim();
const basic = 'Basic ' + Buffer.from('admin:' + password).toString('base64');
const checks = [];
const metricsBase = process.env.MIROIR_METRICS_BASE || 'http://127.0.0.1:5003';
const expectedTargets = (process.env.MIROIR_API_TARGETS || 'host.docker.internal:5003').split(',');

async function check(name, action) {
    await action();
    checks.push(name);
    console.log('PASS', name);
}

async function query(expression) {
    const response = await fetch('http://127.0.0.1:9090/api/v1/query?query=' + encodeURIComponent(expression));
    const body = await response.json();
    assert.equal(body.status, 'success');
    return body.data.result;
}

(async () => {
    await check('No metrics without the dedicated token', async () => {
        for (const authorization of ['', 'Bearer incorrect', 'Bearer eyJhbGciOiJIUzI1NiJ9.e30.invalid']) {
            const response = await fetch(metricsBase + '/actuator/prometheus', {
                headers: authorization ? { Authorization: authorization } : {},
            });
            assert.equal(response.status, 403);
        }
    });
    await check('Health is public and does not disclose component details', async () => {
        const response = await fetch(metricsBase + '/actuator/health');
        assert.equal(response.status, 200);
        const body = await response.json();
        assert.equal(body.status, 'UP');
        assert(!body.components);
    });
    await check('Sensitive Actuator endpoints remain blocked', async () => {
        for (const endpoint of ['env', 'configprops', 'heapdump', 'info']) {
            const response = await fetch(metricsBase + '/actuator/' + endpoint, {
                headers: { Authorization: 'Bearer ' + token },
            });
            assert.equal(response.status, 403);
        }
    });
    await check('Metrics credential grants no access to shop API', async () => {
        const response = await fetch('http://127.0.0.1:5003/api/shop-products', {
            headers: { Authorization: 'Bearer ' + token },
        });
        assert.equal(response.status, 401);
    });
    await check('Existing catalog API and response contract still work', async () => {
        for (let index = 0; index < 3; index++) {
            const response = await fetch('http://127.0.0.1:5003/api/catalog/products?limit=1');
            assert.equal(response.status, 200);
            const body = await response.json();
            assert.equal(body.success, true);
            assert.equal(body.code, 200);
            assert(Array.isArray(body.result.products));
        }
    });
    await check('HTTP histograms, JVM, Mongo commands and pool are exported', async () => {
        const response = await fetch(metricsBase + '/actuator/prometheus', {
            headers: { Authorization: 'Bearer ' + token },
        });
        assert.equal(response.status, 200);
        assert.match(response.headers.get('content-type'), /text|openmetrics/);
        const body = await response.text();
        for (const metric of ['http_server_requests_seconds_bucket', 'jvm_memory_used_bytes',
            'mongodb_driver_commands_seconds_bucket', 'mongodb_driver_pool_size',
            'mongodb_driver_pool_checkedout', 'mongodb_driver_pool_waitqueuesize']) {
            assert(body.includes(metric), metric);
        }
        assert(!body.includes(token));
        assert(!body.includes('mongodb+srv://'));
        assert(!body.includes('Authorization:'));
    });
    await check('Prometheus scrapes the authenticated API target successfully', async () => {
        for (let attempt = 0; attempt < 30; attempt++) {
            const result = await query('up{job="miroir-api"}');
            if (expectedTargets.every(target => result.some(row => row.metric.instance === target && row.value[1] === '1'))) return;
            await new Promise(resolve => setTimeout(resolve, 1000));
        }
        throw Error('API scrape did not become healthy');
    });
    await check('Prometheus stores actual API and Mongo command metrics', async () => {
        for (const expr of ['sum(http_server_requests_seconds_count{job="miroir-api",uri="/api/catalog/products"})',
            'sum(mongodb_driver_commands_seconds_count{job="miroir-api",collection="products"})']) {
            for (let attempt = 0; attempt < 20; attempt++) {
                const result = await query(expr);
                if (result.length && Number(result[0].value[1]) > 0) break;
                if (attempt === 19) throw Error('Missing stored metric: ' + expr);
                await new Promise(resolve => setTimeout(resolve, 1000));
            }
        }
    });
    await check('Grafana provisions all dashboards and a healthy Prometheus datasource', async () => {
        const response = await fetch('http://127.0.0.1:3000/api/search?type=dash-db', { headers: { Authorization: basic } });
        assert.equal(response.status, 200);
        const dashboards = await response.json();
        for (const uid of ['miroir-api', 'miroir-mongodb-client', 'miroir-mongodb-server']) {
            assert(dashboards.some(item => item.uid === uid), uid);
        }
        const health = await fetch('http://127.0.0.1:3000/api/datasources/uid/miroir-prometheus/health', { headers: { Authorization: basic } });
        assert.equal(health.status, 200);
        assert.equal((await health.json()).status, 'OK');
    });
    await check('Every dashboard PromQL expression parses in the running Prometheus', async () => {
        for (const file of fs.readdirSync(path.join(root, 'monitoring/grafana/dashboards'))) {
            const dashboard = JSON.parse(fs.readFileSync(path.join(root, 'monitoring/grafana/dashboards', file)));
            for (const panel of dashboard.panels) for (const target of panel.targets || []) {
                await query(target.expr.replaceAll('$__rate_interval', '1m'));
            }
        }
    });
    if (process.argv.includes('--with-exporter')) {
        await check('Optional MongoDB server dashboard receives actual local exporter metrics', async () => {
            const dashboard = JSON.parse(fs.readFileSync(path.join(root, 'monitoring/grafana/dashboards/miroir-mongodb-server.json')));
            for (const panel of dashboard.panels) for (const target of panel.targets || []) {
                const result = await query(target.expr.replaceAll('$__rate_interval', '2m'));
                assert(result.length > 0, 'Missing exporter series: ' + panel.title);
            }
            const result = await query('mongodb_up{job="miroir-mongodb"}');
            assert(result.every(row => row.value[1] === '1'));
        });
    }
    fs.writeFileSync(path.join(root, 'work/monitoring-validation.json'), JSON.stringify({
        at: new Date().toISOString(), status: 'passed', checks, readOnly: true,
        serverLevelAtlasMetrics: 'Not configured: Free/Flex or unknown tier; application-level Mongo metrics verified',
        optionalExporterVerifiedOnLocalMongo: process.argv.includes('--with-exporter'),
    }, null, 2));
    console.log(checks.length, 'monitoring checks passed');
})().catch(error => { console.error(error.message); process.exitCode = 1; });
