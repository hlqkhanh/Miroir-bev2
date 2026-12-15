// Isolated parallel runtime: no worker/index initialization and no replacement of an existing process.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');

const root = path.resolve(__dirname, '..');
const live = process.argv.includes('--live');
const environment = { ...process.env };
if (live) {
    const envFile = path.resolve(root, '../miroir/backend/.env');
    for (const line of fs.readFileSync(envFile, 'utf8').split(/\r?\n/)) {
        const match = line.match(/^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$/);
        if (match) environment[match[1]] = match[2].replace(/^(['"])(.*)\1$/, '$2');
    }
} else {
    const state = JSON.parse(fs.readFileSync(path.join(root, 'work/test-state.json')));
    assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
    Object.assign(environment, {
        MONGODB_URI: state.uri,
        MONGODB_DB_NAME: state.dbName,
        JWT_SECRET: 'miroir-isolated-e2e-secret-not-for-production',
        MIROIR_PROFILE: 'test',
    });
}

const runtime = path.join(root, 'work/monitoring-runtime');
fs.mkdirSync(runtime, { recursive: true });
const stop = path.join(runtime, 'stop');
assert(!fs.existsSync(stop), 'Previous stop marker exists; inspect the owned runtime before restarting.');
const jar = path.join(runtime, 'miroir.jar');
fs.copyFileSync(path.join(root, 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar'), jar);
Object.assign(environment, {
    PORT: '5017', MANAGEMENT_PORT: '5010', SOCKET_ENABLED: 'false',
    WORKERS_ENABLED: 'false', MONGO_INITIALIZE_INDEXES: 'false',
    MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE: 'health,info,prometheus',
    MIROIR_METRICS_TOKEN: fs.readFileSync(path.join(root, 'monitoring/secrets/metrics_token'), 'utf8').trim(),
    MIROIR_ENVIRONMENT: live ? 'local-atlas' : 'local-fixture',
    LOGGING_LEVEL_ORG_MONGODB_DRIVER: 'WARN',
});
const log = fs.openSync(path.join(root, 'work/monitoring-server.log'), 'w');
const java = environment.JAVA_HOME
    ? path.join(environment.JAVA_HOME, 'bin/java.exe')
    : 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe';
const child = spawn(java, ['-Xms128m', '-Xmx512m', '-jar', jar], {
    cwd: root, windowsHide: true, stdio: ['ignore', log, log], env: environment,
});
fs.writeFileSync(path.join(runtime, 'process.json'), JSON.stringify({
    pid: child.pid, api: 5017, management: 5010, liveDatabase: live, workers: false, initializeIndexes: false,
}, null, 2));
console.log('Started owned monitoring runtime:', child.pid, live ? '(Atlas configuration)' : '(local fixture)');
const timer = setInterval(() => { if (fs.existsSync(stop)) child.kill(); }, 1000);
child.on('exit', code => { clearInterval(timer); console.log('Monitoring runtime exited:', code); process.exitCode = code || 0; });
process.on('SIGINT', () => child.kill());
process.on('SIGTERM', () => child.kill());
