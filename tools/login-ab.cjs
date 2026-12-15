// Matched A/B experiment: one shared dataset, identical runtime, AB then BA order.
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const os = require('node:os');
const assert = require('node:assert/strict');
const { createHash, randomBytes, randomUUID } = require('node:crypto');
const { createRequire } = require('node:module');
const { spawn, execFileSync } = require('node:child_process');
const { performance } = require('node:perf_hooks');
const root = path.resolve(__dirname, '..');
const deps = createRequire(path.join(root, '../miroir/backend/package.json'));
const { MongoClient } = deps('mongodb');
const bcrypt = deps('bcryptjs');
const read = file => JSON.parse(fs.readFileSync(path.join(root, file)));
const state = read('work/test-state.json');
const runtimeFile = process.env.LOGIN_RUNTIME_FILE || 'work/distributed-processes.json';
let runtime = read(runtimeFile);
const apiPorts = ['api-1', 'api-2'].map(id => runtime.instances.find(instance => instance.id === id).port);
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/') && state.dbName.endsWith('_java'));
assert(runtime.fixture && runtime.gatewayPort === 5001, 'Only the localhost fixture is permitted');
const users = 1000;
const deadlineMs = 90000;
const cooldownSeconds = 20;
const tuning = process.env.LOGIN_NGINX_TUNING === 'true';
const networkCompare = process.env.LOGIN_NETWORK_COMPARE === 'true';
const repeatOnly = process.env.LOGIN_REPEAT_ONLY === 'true';
assert(Number(tuning) + Number(networkCompare) + Number(repeatOnly) <= 1, 'Select one experiment');
if (repeatOnly) assert(runtime.dockerApi, 'Repeat requires the current Docker API topology');
const outputFamily = repeatOnly ? 'login-repeat' : networkCompare ? 'login-network-ab' : tuning ? 'login-nginx-tuning' : 'login-ab';
const activeConfigFile = runtime.dockerApi ? 'deploy/distributed/nginx.docker-api.conf' : 'deploy/distributed/nginx.conf';
const newNginxConfig = fs.readFileSync(path.join(root, 'deploy/distributed/nginx.conf'), 'utf8');
if (tuning) {
    assert(newNginxConfig.includes('proxy_connect_timeout 5s;'));
    assert.equal((newNginxConfig.match(/max_fails=3/g) || []).length, 2);
}
const oldNginxConfig = newNginxConfig.replace('proxy_connect_timeout 5s;', 'proxy_connect_timeout 2s;')
    .replaceAll('max_fails=3', 'max_fails=1');
const configHash = text => createHash('sha256').update(text).digest('hex');
let activeProfile;
const runId = new Date().toISOString().replaceAll(/[:.]/g, '-') + '-' + randomUUID().slice(0, 8);
const output = path.join(root, 'work', outputFamily, runId);
fs.mkdirSync(output, { recursive: true });
const prefix = ('login-ab-' + runId).toLowerCase();
const password = randomBytes(24).toString('base64url');
const client = new MongoClient(state.uri);
const digest = value => createHash('sha256').update(JSON.stringify(value)).digest('hex');
const fileDigest = file => createHash('sha256').update(fs.readFileSync(path.join(root, file))).digest('hex');
const report = {
    runId, status: 'running', fixtureOnly: true, database: state.dbName, users,
    order: repeatOnly ? ['A1-repeat'] : networkCompare
        ? ['A1-native', 'B1-native', 'B1-docker', 'A1-docker', 'A2-docker', 'B2-docker', 'B2-native', 'A2-native']
        : tuning
        ? ['A1-old', 'B1-old', 'A1-new', 'B1-new', 'B2-new', 'A2-new', 'B2-old', 'A2-old']
        : ['A1', 'B1', 'B2', 'A2'],
    tuning, networkCompare, repeatOnly, deadlineMs, cooldownSeconds,
    requestModel: 'One HTTP POST per user per case; no client retry, no ramp-up, no browser during measured bursts',
    cases: {
        A: '1000 client connections to Nginx 5001, proxying to the two APIs',
        B: '500 direct client connections to API 5101 + 500 to API 5102, interleaved in one dispatch loop',
    },
    bcryptCost: 12, sharedTestCredential: true, credentialsSaved: false,
    logicalCpus: os.cpus().length, cpuModel: os.cpus()[0].model,
    hostMemoryGB: os.totalmem() / 1024 ** 3, platform: os.platform(), nodeVersion: process.version,
    runtime, nginxConfigSha256: fileDigest(activeConfigFile),
    artifactSha256: fileDigest('work/distributed/miroir.jar'), runs: [],
};
if (tuning) {
    report.nginxProfiles = {
        old: { connectTimeoutSeconds: 2, maxFails: 1, failTimeoutSeconds: 3, sha256: configHash(oldNginxConfig) },
        new: { connectTimeoutSeconds: 5, maxFails: 3, failTimeoutSeconds: 3, sha256: configHash(newNginxConfig) },
    };
    report.profileChanges = [];
}
if (networkCompare) {
    assert.equal(runtime.dockerApi, false, 'Start the native fixture control first');
    report.topologyConfigSha256 = {
        native: fileDigest('deploy/distributed/nginx.conf'),
        docker: fileDigest('deploy/distributed/nginx.docker-api.conf'),
    };
    const dockerConfig = fs.readFileSync(path.join(root, 'deploy/distributed/nginx.docker-api.conf'), 'utf8');
    assert.equal(dockerConfig.replaceAll('api-1:5101', 'host.docker.internal:5101')
        .replaceAll('api-2:5102', 'host.docker.internal:5102'), newNginxConfig);
    assert(newNginxConfig.includes('proxy_connect_timeout 5s;'));
    assert.equal((newNginxConfig.match(/max_fails=3/g) || []).length, 2);
    fs.writeFileSync(path.join(output, 'nginx-native.conf'), newNginxConfig);
    fs.writeFileSync(path.join(output, 'nginx-docker.conf'), dockerConfig);
}
let db;
const save = () => {
    fs.writeFileSync(path.join(output, 'comparison.json'), JSON.stringify(report, null, 2));
    fs.mkdirSync(path.join(root, 'work', outputFamily), { recursive: true });
    fs.writeFileSync(path.join(root, 'work', outputFamily, 'latest.json'), JSON.stringify({ directory: output, status: report.status }, null, 2));
};
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
function powershell(file, args, logPath) {
    return new Promise((resolve, reject) => {
        const fd = fs.openSync(logPath, 'w');
        const child = spawn('pwsh.exe', ['-NoProfile', '-File', file, ...args],
            { cwd: root, windowsHide: true, stdio: ['ignore', fd, fd] });
        child.once('error', error => { fs.closeSync(fd); reject(error); });
        child.once('exit', code => { fs.closeSync(fd); code === 0 ? resolve() : reject(new Error(`${file} exited ${code}; see ${logPath}`)); });
    });
}
function composeArgs() {
    return ['compose', ...(runtime.composeFiles || ['deploy/distributed/compose.yml']).flatMap(file => ['-f', file])];
}
function archiveRuntime(label) {
    for (const instance of runtime.instances) {
        if (instance.container) {
            const logs = execFileSync('docker', [...composeArgs(), 'logs', '--no-color', instance.id],
                { cwd: root, encoding: 'utf8', windowsHide: true, stdio: 'pipe', maxBuffer: 30 * 1024 * 1024 });
            fs.writeFileSync(path.join(output, `${label}-${instance.id}.log`), logs);
        } else {
            for (const suffix of ['.log', '.err.log']) fs.copyFileSync(path.join(root, 'work/distributed/' + instance.id + suffix), path.join(output, label + '-' + instance.id + suffix));
        }
    }
}
async function activateTopology(topology) {
    if (!networkCompare || !!runtime.dockerApi === (topology === 'docker')) return;
    console.log(`TOPOLOGY switching to ${topology}; keeping fixture data and JAR`);
    archiveRuntime(`before-switch-${report.runs.length}`);
    await powershell('tools/stop-distributed.ps1', [], path.join(output, `stop-${report.runs.length}.log`));
    await powershell('tools/start-distributed.ps1', ['-Fixture', ...(topology === 'docker' ? ['-DockerApi'] : [])], path.join(output, `start-${topology}-${report.runs.length}.log`));
    runtime = read('work/distributed-processes.json');
    assert(runtime.fixture && runtime.gatewayPort === 5001);
    assert.equal(runtime.artifactSha256.toLowerCase(), report.artifactSha256);
    report.topologyChanges ||= [];
    report.topologyChanges.push({ at: new Date().toISOString(), topology, runtime });
    save();
}
async function activateProfile(profile) {
    if (!tuning || activeProfile === profile) return;
    const current = read('work/distributed-processes.json');
    assert(current.fixture && current.gatewayPort === 5001, 'Profile switching requires the fixture gateway');
    const settings = report.nginxProfiles[profile];
    fs.writeFileSync(path.join(root, 'deploy/distributed/nginx.conf'), profile === 'old' ? oldNginxConfig : newNginxConfig);
    const execNginx = args => execFileSync('docker', ['compose', '-f', 'deploy/distributed/compose.yml',
        'exec', '-T', 'gateway', 'nginx', ...args],
        { cwd: root, windowsHide: true, encoding: 'utf8', stdio: 'pipe', timeout: 15000 });
    execNginx(['-t']);
    const effective = execNginx(['-T']);
    assert(effective.includes(`proxy_connect_timeout ${settings.connectTimeoutSeconds}s;`));
    assert.equal((effective.match(new RegExp(`max_fails=${settings.maxFails}`, 'g')) || []).length, 2);
    execNginx(['-s', 'reload']);
    await sleep(3000);
    activeProfile = profile;
    report.profileChanges.push({ profile, at: new Date().toISOString(), syntaxValidated: true, settings });
    console.log(`NGINX ${profile}: connect=${settings.connectTimeoutSeconds}s, max_fails=${settings.maxFails}`);
}
function quantile(values, p) {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    const i = (sorted.length - 1) * p;
    return sorted[Math.floor(i)] + (sorted[Math.ceil(i)] - sorted[Math.floor(i)]) * (i % 1);
}
async function health(port, timeout = 30000) {
    const start = performance.now();
    try {
        const response = await fetch(`http://127.0.0.1:${port}/api/health`, { signal: AbortSignal.timeout(timeout) });
        return { port, status: response.status, ms: performance.now() - start };
    } catch (error) { return { port, status: 0, error: error.name, ms: performance.now() - start }; }
}
function login(index, port, agent, startAt, tokenSink) {
    const start = performance.now();
    const body = Buffer.from(JSON.stringify({ email: `${prefix}-${index}@load.miroir.test`, password }));
    const row = { index, targetPort: port, dispatchMs: start - startAt, status: 0, success: false };
    return new Promise(resolve => {
        let finished = false;
        const finish = error => {
            if (finished) return;
            finished = true;
            row.ms = performance.now() - start;
            row.completedMs = performance.now() - startAt;
            if (error) row.error = error.code || error.name;
            resolve(row);
        };
        const request = http.request(`http://127.0.0.1:${port}/api/user-auth/login`, {
            method: 'POST', agent, signal: AbortSignal.timeout(deadlineMs),
            headers: { 'Content-Type': 'application/json', 'Content-Length': body.length },
        }, response => {
            row.status = response.statusCode;
            row.instance = response.headers['x-instance-id'] || 'unknown';
            row.ttfbMs = performance.now() - start;
            let text = '';
            response.setEncoding('utf8');
            response.on('data', chunk => { if (text.length < 200000) text += chunk; });
            response.on('end', () => {
                try {
                    const result = JSON.parse(text);
                    row.success = row.status === 200 && result.success === true && result.code === 200
                        && typeof result.result?.token === 'string'
                        && result.result.token.split('.').length === 3
                        && result.result.user?.id === `${prefix}-${index}`;
                    if (row.success) tokenSink.token = result.result.token;
                    else if (typeof result.message === 'string') row.message = result.message;
                } catch { row.error = 'NON_JSON_RESPONSE'; }
                finish();
            });
            response.on('error', finish);
            response.on('aborted', () => finish({ code: 'RESPONSE_ABORTED' }));
        });
        request.on('socket', socket => socket.once('connect', () => {
            row.connectedMs = performance.now() - startAt;
        }));
        request.on('error', finish);
        request.end(body);
    });
}
async function datasetDigest() {
    return digest(await db.collection('users').find({ loadTestRunId: runId }, {
        projection: { _id: 0, id: 1, email: 1, passwordHash: 1, status: 1, createdAt: 1, updatedAt: 1 },
    }).sort({ id: 1 }).toArray());
}
async function runCase(label) {
    const topology = networkCompare ? (label.endsWith('-docker') ? 'docker' : 'native') : null;
    await activateTopology(topology);
    const profile = tuning ? (label.endsWith('-old') ? 'old' : 'new') : null;
    await activateProfile(profile);
    assert.equal(await datasetDigest(), report.datasetSha256, 'Fixture data changed between cases');
    const expectedConfigHash = tuning ? report.nginxProfiles[profile].sha256 : report.nginxConfigSha256;
    const configFile = runtime.dockerApi ? 'deploy/distributed/nginx.docker-api.conf' : 'deploy/distributed/nginx.conf';
    if (!networkCompare) assert.equal(fileDigest(configFile), expectedConfigHash);
    if (networkCompare) assert.equal(fileDigest(configFile), report.topologyConfigSha256[topology]);
    assert.equal(fileDigest('work/distributed/miroir.jar'), report.artifactSha256);
    assert.deepEqual(read(runtimeFile).instances, runtime.instances, 'Runtime changed');
    assert.equal(digest(await db.collection('users').listIndexes().toArray()), report.indexDefinitionsSha256);
    const folder = path.join(output, label);
    fs.mkdirSync(folder);
    const run = { label, mode: label[0], nginxProfile: profile, topology, runtime,
        nginxConfigSha256: fileDigest(configFile), datasetSha256: await datasetDigest(), warmup: [] };
    const tokenSink = {};
    const warmAgent = new http.Agent({ keepAlive: false });
    for (let i = 0; i < 12; i++) {
        const port = [5001, ...apiPorts][i % 3];
        const row = await login(i, port, warmAgent, performance.now(), tokenSink);
        assert(row.success, `${label}: warmup login failed on ${port}`);
        run.warmup.push({ port, ms: row.ms });
    }
    warmAgent.destroy();
    run.healthBefore = await Promise.all([5001, ...apiPorts].map(port => health(port)));
    assert(run.healthBefore.every(row => row.status === 200));
    const logFd = fs.openSync(path.join(folder, 'monitor.log'), 'w');
    const stopFile = path.join(folder, 'stop-monitor');
    const monitor = spawn('pwsh.exe', ['-NoProfile', '-File', path.join(__dirname, 'monitor-login-burst.ps1'),
        '-OutputPath', path.join(folder, 'resources.jsonl'), '-StopPath', stopFile,
        '-RuntimePath', path.join(root, runtimeFile)],
        { cwd: root, windowsHide: true, stdio: ['ignore', logFd, logFd] });
    await sleep(2500);
    const agent = new http.Agent({ keepAlive: false, maxSockets: users, maxTotalSockets: users });
    let progress;
    const rows = [];
    try {
        run.startedAt = new Date().toISOString();
        const start = performance.now();
        console.log(`START ${label}: ${run.mode === 'A' ? '1000 via Nginx' : '500 direct per API'}`);
        progress = setInterval(() => console.log(`${label}: ${rows.length}/1000 completed, ${rows.filter(row => row.success).length} successful`), 10000);
        await Promise.all(Array.from({ length: users }, (_, index) =>
            login(index, run.mode === 'A' ? 5001 : apiPorts[index % 2], agent, start, tokenSink)
                .then(row => { rows.push(row); })));
        run.wallSeconds = (performance.now() - start) / 1000;
        run.finishedAt = new Date().toISOString();
        clearInterval(progress);
        fs.writeFileSync(path.join(folder, 'requests.jsonl'), rows.map(row => JSON.stringify(row)).join('\n'));
        assert.equal(rows.length, users);
        assert.equal(new Set(rows.map(row => row.index)).size, users);
        const success = rows.filter(row => row.success);
        run.successful = success.length;
        run.failed = users - success.length;
        run.allLoginsSuccessful = run.failed === 0;
        run.errorPercent = run.failed / users * 100;
        run.dispatchSpanMs = Math.max(...rows.map(row => row.dispatchMs));
        run.successfulRpsAcrossBurst = success.length / run.wallSeconds;
        run.successLatencyMs = {
            min: quantile(success.map(row => row.ms), 0), p50: quantile(success.map(row => row.ms), .5),
            p95: quantile(success.map(row => row.ms), .95), p99: quantile(success.map(row => row.ms), .99),
            max: quantile(success.map(row => row.ms), 1),
        };
        for (const [name, field] of [['statusCounts', 'status'], ['errorCounts', 'error'], ['targetCounts', 'targetPort'], ['instanceCounts', 'instance']]) {
            run[name] = rows.reduce((counts, row) => {
                if (name === 'errorCounts' && !row.error) return counts;
                const key = row[field] ?? 'unknown'; counts[key] = (counts[key] || 0) + 1; return counts;
            }, {});
        }
        run.completedWithinSeconds = Object.fromEntries([1, 5, 10, 30, 60, 90].map(seconds =>
            [seconds, success.filter(row => row.completedMs <= seconds * 1000).length]));
        if (run.mode === 'B') assert.deepEqual(run.targetCounts, Object.fromEntries(apiPorts.map(port => [port, 500])));
        const recoveryStart = performance.now();
        run.healthImmediatelyAfter = await Promise.all([5001, ...apiPorts].map(port => health(port, 5000)));
        run.healthAfter = run.healthImmediatelyAfter;
        run.recoveryChecks = [{ offsetMs: 0, health: run.healthAfter }];
        // Passive fail_timeout may still be active even when both JVMs are healthy.
        // Recovery checks are outside the measured burst and must not change its outcome.
        while (!run.healthAfter.every(row => row.status === 200)
                && performance.now() - recoveryStart < 30000) {
            await sleep(1000);
            run.healthAfter = await Promise.all([5001, ...apiPorts].map(port => health(port, 3000)));
            run.recoveryChecks.push({ offsetMs: performance.now() - recoveryStart, health: run.healthAfter });
        }
        run.recoveryDelayMs = performance.now() - recoveryStart;
        assert(run.healthAfter.every(row => row.status === 200), `${label}: runtime did not recover within 30s`);
        if (tokenSink.token) {
            const response = await fetch(`http://127.0.0.1:${apiPorts[0]}/api/user-auth/me`, {
                headers: { Authorization: 'Bearer ' + tokenSink.token }, signal: AbortSignal.timeout(30000),
            });
            run.issuedTokenVerified = response.status === 200 && (await response.json()).success === true;
            assert(run.issuedTokenVerified);
        }
        assert.equal(await datasetDigest(), report.datasetSha256);
        const gatewayLog = execFileSync('docker', [...composeArgs(), 'logs', '--no-color', '--since', run.startedAt, 'gateway'],
            { cwd: root, encoding: 'utf8', windowsHide: true, stdio: 'pipe', maxBuffer: 20 * 1024 * 1024 });
        fs.writeFileSync(path.join(folder, 'nginx.log'), gatewayLog);
        run.nginx = {
            upstreamConnectTimeoutEvents: (gatewayLog.match(/upstream timed out/g) || []).length,
            noLiveUpstreamEvents: (gatewayLog.match(/no live upstreams/g) || []).length,
            connectionLimitEvents: (gatewayLog.match(/worker_connections are not enough|too many open files/gi) || []).length,
        };
        run.status = 'completed';
    } finally {
        clearInterval(progress);
        agent.destroy();
        fs.writeFileSync(stopFile, 'done');
        await new Promise(resolve => {
            if (monitor.exitCode !== null) return resolve();
            monitor.once('exit', resolve); setTimeout(resolve, 5000).unref();
        });
        fs.closeSync(logFd);
        const resourcePath = path.join(folder, 'resources.jsonl');
        if (fs.existsSync(resourcePath)) {
            const samples = fs.readFileSync(resourcePath, 'utf8').trim().split('\n').filter(Boolean).map(JSON.parse);
            run.resources = { samples: samples.length, peakHostCpuPercent: Math.max(...samples.map(row => Number(row.hostCpuPercent) || 0)),
                processes: Object.fromEntries(['api-1', 'api-2', 'worker-1'].map(id => {
                    const values = samples.flatMap(row => row.processes).filter(row => row.id === id);
                    return [id, { peakWorkingSetMB: Math.max(...values.map(row => row.workingSetMB)),
                        peakPrivateMB: Math.max(...values.map(row => row.privateMB)), peakThreads: Math.max(...values.map(row => row.threads)) }];
                })) };
        }
        fs.writeFileSync(path.join(folder, 'report.json'), JSON.stringify(run, null, 2));
    }
    report.runs.push(run); save();
    console.log(`DONE ${label}: ${run.successful}/1000 success; p95(success)=${run.successLatencyMs.p95?.toFixed(0)}ms; wall=${run.wallSeconds.toFixed(2)}s`);
}
(async () => {
    await client.connect(); db = client.db(state.dbName);
    const hash = await bcrypt.hash(password, 12);
    const createdAt = new Date();
    await db.collection('users').insertMany(Array.from({ length: users }, (_, index) => ({
        id: `${prefix}-${index}`, email: `${prefix}-${index}@load.miroir.test`, name: `AB customer ${index}`,
        passwordHash: hash, status: 'active', profileCompleted: true, profileSkipped: false,
        profile: {}, favoriteProductIds: [], createdAt, updatedAt: createdAt, loadTestRunId: runId,
    })));
    report.fixtureUsersCreated = await db.collection('users').countDocuments({ loadTestRunId: runId });
    assert.equal(report.fixtureUsersCreated, users);
    report.datasetSha256 = await datasetDigest();
    const indexes = await db.collection('users').listIndexes().toArray();
    report.indexDefinitionsSha256 = digest(indexes);
    report.userIndexes = indexes.map(({ name, key, unique }) => ({ name, key, unique: !!unique }));
    report.hasEmailIndex = indexes.some(index => index.key.email === 1);
    fs.copyFileSync(path.join(root, activeConfigFile), path.join(output, 'nginx.conf'));
    if (tuning) {
        fs.writeFileSync(path.join(output, 'nginx-old.conf'), oldNginxConfig);
        fs.writeFileSync(path.join(output, 'nginx-new.conf'), newNginxConfig);
    }
    save();
    console.log(`Prepared one dataset of ${users} users; email index=${report.hasEmailIndex}; order=${report.order.join(' → ')}`);
    for (const label of report.order) {
        if (report.runs.length) { console.log(`Cooldown ${cooldownSeconds}s before ${label}`); await sleep(cooldownSeconds * 1000); }
        await runCase(label);
    }
    archiveRuntime('backend');
    report.status = 'completed';
    report.finishedAt = new Date().toISOString();
})().catch(error => {
    report.status = 'harness_failed'; report.harnessError = error.message;
    console.error(error.stack); process.exitCode = 1;
}).finally(async () => {
    if (networkCompare) {
        try { await activateTopology('docker'); report.finalTopology = 'docker'; }
        catch (error) { report.status = 'restore_failed'; report.restoreError = error.message; process.exitCode = 1; }
    }
    if (tuning) {
        try {
            // The requested 5s / max_fails=3 settings remain active after the control runs.
            await activateProfile('new');
            fs.writeFileSync(path.join(root, 'deploy/distributed/nginx.conf'), newNginxConfig);
            report.finalNginxProfile = 'new';
        } catch (error) {
            fs.writeFileSync(path.join(root, 'deploy/distributed/nginx.conf'), newNginxConfig);
            report.status = 'restore_failed'; report.restoreError = error.message; process.exitCode = 1;
        }
    }
    if (db) {
        report.fixtureUsersDeleted = (await db.collection('users').deleteMany({ loadTestRunId: runId })).deletedCount;
        report.fixtureUsersRemaining = await db.collection('users').countDocuments({ loadTestRunId: runId });
    }
    await client.close(); save();
    console.log('Saved A/B comparison:', path.relative(root, output));
});
