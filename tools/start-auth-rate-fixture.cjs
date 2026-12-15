// Isolated fixture for auth quota/outage tests. Live gateway and Redis stay untouched.
const fs = require('node:fs');
const path = require('node:path');
const cp = require('node:child_process');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const directory = path.join(root, process.env.AUTH_VALIDATION_DIRECTORY || 'work/auth-rate-validation');
fs.mkdirSync(directory, { recursive: true });
const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
const template = JSON.parse(fs.readFileSync(path.join(root, 'work/login-repeat-isolated/compose.json')));
template.name = 'miroir-auth-validation';
fs.copyFileSync(path.join(root, 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar'), path.join(directory, 'miroir.jar'));
for (const id of ['api-1', 'api-2']) {
    const service = template.services[id];
    service.volumes = [path.join(directory, 'miroir.jar').replaceAll('\\', '/') + ':/app/miroir.jar:ro'];
    service.environment.AUTH_RATE_LIMIT_ENABLED = 'true';
    service.environment.MONGODB_URI = state.uri.replace('127.0.0.1', 'host.docker.internal');
    service.environment.MONGODB_DB_NAME = state.dbName;
    service.environment.MIROIR_PROFILE = 'docker-fixture';
    service.environment.JWT_SECRET = 'miroir-isolated-e2e-secret-not-for-production';
    service.environment.WORKERS_ENABLED = 'false';
    service.environment.AUTH_REDIS_HOST = 'auth-redis';
    service.environment.AUTH_REDIS_PORT = '6379';
    service.environment.MIROIR_TEST_MAILBOX = '/tmp/auth-mailbox.json';
    delete service.environment.MIROIR_METRICS_TOKEN;
}
template.services['auth-redis'] = {
    image: 'redis:7.4-alpine', ports: ['127.0.0.1:6391:6379'], mem_limit: '128m',
    command: ['redis-server', '--maxmemory', '64mb', '--maxmemory-policy', 'noeviction', '--save', '', '--appendonly', 'no'],
};
const file = path.join(directory, 'compose.json');
fs.writeFileSync(file, JSON.stringify(template, null, 2));
cp.execFileSync('docker', ['compose', '-f', file, 'up', '-d'], { cwd: root, stdio: 'inherit', windowsHide: true });
(async () => {
    for (let i = 0; i < 120; i++) {
        try {
            const responses = await Promise.all([5201, 5202].map(port => fetch(`http://127.0.0.1:${port}/api/health`, { signal: AbortSignal.timeout(1000) })));
            if (responses.every(response => response.status === 200)) {
                const gateway = await fetch('http://127.0.0.1:5001/api/health', { signal: AbortSignal.timeout(1000) });
                if (gateway.status !== 200) continue;
                console.log('Auth fixture ready: Nginx 5001, API 5201/5202, isolated auth Redis 6391');
                return;
            }
        } catch {}
        await new Promise(resolve => setTimeout(resolve, 500));
    }
    throw Error('Auth fixture startup failed; inspect Docker logs');
})().catch(error => { console.error(error.message); process.exitCode = 1; });
