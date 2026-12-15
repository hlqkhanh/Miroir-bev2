import http from 'k6/http';
import { check } from 'k6';
import execution from 'k6/execution';
import { Counter, Gauge, Rate, Trend } from 'k6/metrics';

const fixture = JSON.parse(open(__ENV.CATALOG_FIXTURE));
const base = __ENV.BASE_URL || 'http://127.0.0.1:5003';
const rate = Number(__ENV.TARGET_RPS || 1);
const duration = Number(__ENV.DURATION_SECONDS || 60);
const p95Limit = Number(__ENV.P95_LIMIT_MS || 1000);
const saturation = __ENV.TEST_MODE === 'saturation';
const breakpoint = __ENV.TEST_MODE === 'breakpoint';
const concurrency = Number(__ENV.CONCURRENCY || 1);
const latency = new Trend('catalog_latency', true);
const errors = new Rate('catalog_errors');
const completed = new Counter('catalog_completed');
const successful = new Counter('catalog_successful');
const perCaseLatency = new Trend('catalog_case_latency', true);
const started = new Counter('catalog_started');
const stageStartedAt = new Gauge('catalog_stage_started_at');

if (!/^http:\/\/(127\.0\.0\.1|localhost):5003$/.test(base)) {
    throw new Error('This live-catalog test only allows the explicitly authorized localhost backend 5003.');
}
if (!breakpoint && (!Number.isFinite(rate) || rate <= 0 || rate > 100 || !Number.isInteger(rate * 10))) {
    throw new Error('TARGET_RPS must be between 0.1 and 100, in steps of 0.1.');
}
if (!Number.isInteger(duration) || duration < 5 || duration > 600) {
    throw new Error('DURATION_SECONDS must be between 5 and 600.');
}
const totalWeight = fixture.cases.reduce((sum, item) => sum + item.weight, 0);
if (totalWeight !== 100) throw new Error('Case weights must total 100.');
for (const item of fixture.cases) {
    if (!/^\/api\/catalog\/(products\?|outfits\?|shops\/[^/?]+$)/.test(item.path)) {
        throw new Error('Only the read-only catalog allowlist can be load tested.');
    }
}

const thresholds = {
    catalog_latency: (saturation || breakpoint) ? ['p(95)<120000'] : [
        `p(95)<${p95Limit}`,
        { threshold: 'p(95)<5000', abortOnFail: true, delayAbortEval: '15s' },
    ],
    catalog_errors: breakpoint ? ['rate<0.01'] : [
        'rate<0.01',
        { threshold: saturation ? 'rate<0.25' : 'rate<0.05',
            abortOnFail: true, delayAbortEval: saturation ? '30s' : '15s' },
    ],
    dropped_iterations: ['count==0'],
    checks: ['rate>0.99'],
};
for (const item of fixture.cases) {
    // Register per-case submetrics so the machine-readable summary includes each route variant.
    thresholds[`catalog_case_latency{case:${item.name}}`] = ['p(95)<60000'];
}

export const options = {
    scenarios: {
        catalog: breakpoint ? {
            executor: 'constant-vus', vus: concurrency,
            duration: `${duration}s`, gracefulStop: '65s',
        } : {
            executor: 'constant-arrival-rate',
            rate: rate * 10,
            timeUnit: '10s',
            duration: `${duration}s`,
            preAllocatedVUs: Math.max(12, Math.ceil(rate * (saturation ? 11 : 3))),
            maxVUs: Math.max(24, Math.ceil(rate * (saturation ? 12 : 6))),
            gracefulStop: '12s',
        },
    },
    thresholds,
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
    systemTags: ['name', 'method', 'status', 'scenario', 'expected_response'],
    userAgent: 'miroir-catalog-k6/1.0',
};

export default function () {
    // One iteration = exactly one request. Spread every case throughout a stage deterministically.
    const slot = (execution.scenario.iterationInTest * 37) % 100;
    let cumulative = 0;
    const item = fixture.cases.find(candidate => {
        cumulative += candidate.weight;
        return slot < cumulative;
    });
    const tags = { case: item.name, name: item.metricName };
    if (execution.scenario.iterationInTest === 0) stageStartedAt.add(execution.scenario.startTime);
    started.add(1, tags);
    const response = http.get(base + item.path, {
        tags,
        timeout: breakpoint ? '60s' : '10s',
        redirects: 0,
        headers: { Accept: 'application/json' },
    });
    let body;
    try { body = response.json(); } catch (_) { body = null; }
    const payload = body?.result;
    const valid = response.status === 200 && body?.success === true && body?.code === 200
        && (item.kind === 'shop' ? payload?.id === item.expectedId
            : Array.isArray(payload?.[item.kind]) && payload?.pagination?.page >= 1);
    check(response, { 'HTTP 200 with the expected typed catalog contract': () => valid }, tags);
    completed.add(1, tags);
    if (valid) successful.add(1, tags);
    errors.add(!valid, tags);
    latency.add(response.timings.duration, tags);
    perCaseLatency.add(response.timings.duration, tags);
    if (!valid && execution.scenario.iterationInTest < 10) {
        console.error(JSON.stringify({ case: item.name, status: response.status, errorCode: response.error_code }));
    }
}

export function handleSummary(data) {
    return { [__ENV.SUMMARY_PATH]: JSON.stringify(data, null, 2) };
}
