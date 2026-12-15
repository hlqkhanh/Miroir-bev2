import http from 'k6/http';
import { check } from 'k6';
import execution from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

// Separate profile: summaries plus explicit in-window counters avoid multi-GB raw
// output when Redis makes the closed-loop workload substantially faster.
const fixture = JSON.parse(open(__ENV.CATALOG_FIXTURE));
const seconds = Number(__ENV.DURATION_SECONDS);
const vus = Number(__ENV.CONCURRENCY || 1);
const arrivalRate = Number(__ENV.TARGET_RPS || 0);
if (fixture.cases.reduce((n, item) => n + item.weight, 0) !== 100) {
    throw new Error('Case weights must total 100.');
}
for (const item of fixture.cases) {
    if (!/^\/api\/catalog\/(products(?:\?|\/[^/?]+$)|outfits\?|shops\/[^/?]+$)/.test(item.path)) {
        throw new Error('Only catalog GET routes are allowed.');
    }
}
const started = new Counter('catalog_started');
const completed = new Counter('catalog_completed');
const successful = new Counter('catalog_successful');
const completedInWindow = new Counter('catalog_completed_in_window');
const successfulInWindow = new Counter('catalog_successful_in_window');
const errors = new Rate('catalog_errors');
const latency = new Trend('catalog_latency', true);
const perCase = new Trend('catalog_case_latency', true);
const thresholds = { catalog_errors: ['rate<0.01'] };
for (const item of fixture.cases) {
    thresholds[`catalog_case_latency{case:${item.name}}`] = ['p(95)<60000'];
}
export const options = {
    scenarios: {
        catalog: arrivalRate ? {
            executor: 'constant-arrival-rate', rate: arrivalRate, timeUnit: '1s',
            duration: `${seconds}s`, preAllocatedVUs: 20, maxVUs: 60, gracefulStop: '65s',
        } : {
            executor: 'constant-vus', vus, duration: `${seconds}s`, gracefulStop: '65s',
        },
    },
    thresholds,
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
    systemTags: ['name', 'method', 'status', 'scenario', 'expected_response'],
    userAgent: 'miroir-cache-comparison-k6/1.0',
};

export default function () {
    const slot = execution.scenario.iterationInTest * 37 % 100;
    let weight = 0;
    const item = fixture.cases.find(candidate => (weight += candidate.weight) > slot);
    const tags = { case: item.name, name: item.metricName };
    started.add(1, tags);
    const response = http.get('http://127.0.0.1:5003' + item.path, {
        tags, timeout: '60s', redirects: 0, headers: { Accept: 'application/json' },
    });
    let body;
    try { body = response.json(); } catch (_) { body = null; }
    const payload = body?.result;
    const valid = response.status === 200 && body?.success === true && body?.code === 200
        && (['shop', 'product'].includes(item.kind) ? payload?.id === item.expectedId
            : Array.isArray(payload?.[item.kind]) && payload?.pagination?.page >= 1);
    check(response, { 'HTTP 200 and expected catalog contract': () => valid }, tags);
    completed.add(1, tags);
    if (valid) successful.add(1, tags);
    if (Date.now() < execution.scenario.startTime + seconds * 1000) {
        completedInWindow.add(1, tags);
        if (valid) successfulInWindow.add(1, tags);
    }
    errors.add(!valid, tags);
    latency.add(response.timings.duration, tags);
    perCase.add(response.timings.duration, tags);
}

export function handleSummary(data) {
    return { [__ENV.SUMMARY_PATH]: JSON.stringify(data, null, 2) };
}
