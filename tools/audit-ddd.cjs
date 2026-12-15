// Source inventory and architectural/compatibility checks; never reads .env or connects to a DB.
const fs = require('fs'), path = require('path'), crypto = require('crypto'), assert = require('assert/strict');
const root = path.resolve(__dirname, '..');
const baseline = path.resolve(root, process.env.MIROIR_DDD_BASELINE || 'work/full-ddd-baseline-20261203');
const modules = ['domain', 'application', 'infrastructure', 'controller', 'start'];
const hash = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const read = file => fs.readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
function walk(dir) {
  return fs.existsSync(dir) ? fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? walk(path.join(dir, e.name)) : [path.join(dir, e.name)]) : [];
}
function routes(source) {
  return [...source.matchAll(/@(Request|Get|Post|Put|Patch|Delete)Mapping(?:\s*\([\s\S]*?\))?/g)].map(m => m[0].replace(/\s+/g, ' '));
}
function role(layer, relative, source) {
  if (layer === 'domain') return /Repository\.java$/.test(relative) ? 'typed repository contract' : /Policy\.java$/.test(relative) ? 'pure domain policy / compatibility snapshots' : 'domain model / value / shared utility';
  if (layer === 'infrastructure') return relative.includes('/mongo/') ? 'Mongo mapping / repository / projection adapter' : 'external adapter';
  if (layer === 'controller') return 'HTTP boundary';
  if (layer === 'start') return 'composition / runtime';
  if (/shared\/Store\.java$/.test(relative)) return 'write-capable infrastructure port; query facades use ReadStore';
  if (/ReadStore\.java$/.test(relative)) return 'read-only query port';
  if (/Port\.java$/.test(relative)) return 'application outbound port';
  if (relative.includes('/usecase/')) return 'application use case';
  if (/Commands\.java$|Context\.java$/.test(relative)) return 'typed command coordination';
  if (/Support\.java$/.test(relative)) return 'DTO / query / integration facade delegating business writes';
  return 'application protocol / coordination';
}
const inventory = [], directWrites = [], outerReferences = [], changed = [], added = [], removed = [], changedResources = [], routeChanges = [];
for (const layer of modules) {
  const module = 'miroir-' + layer;
  const sourceRoot = path.join(root, module, 'src');
  const beforeRoot = path.join(baseline, module, 'src');
  assert(fs.existsSync(beforeRoot), 'Missing audit baseline: ' + beforeRoot);
  for (const file of walk(path.join(sourceRoot, 'main/java')).filter(f => f.endsWith('.java'))) {
    const source = read(file), relative = path.relative(root, file).replaceAll('\\', '/');
    const packageName = source.match(/package\s+([\w.]+);/)?.[1] || '';
    inventory.push({ file: relative, layer, package: packageName, role: role(layer, relative, source), readOnlyQueries: /\bReadStore\b/.test(source), domainDelegation: /com\.miroir\.domain\./.test(source) });
    if (layer === 'application') {
      for (const match of source.matchAll(/\b(?:ReadStore|Store)\s+([A-Za-z_]\w*)/g)) {
        const mutation = new RegExp('\\b' + match[1] + '\\s*\\.\\s*(insert|update|delete)\\s*\\(');
        if (mutation.test(source)) directWrites.push(relative);
      }
      if (/com\.miroir\.(infrastructure|controller|config)\./.test(source)) outerReferences.push(relative);
    }
    if (layer === 'controller') {
      const beforeFile = path.join(baseline, relative);
      if (!fs.existsSync(beforeFile) || JSON.stringify(routes(read(beforeFile))) !== JSON.stringify(routes(source))) routeChanges.push(relative);
    }
  }
  for (const beforeFile of walk(beforeRoot)) {
    const relative = path.relative(baseline, beforeFile), current = path.join(root, relative);
    if (!fs.existsSync(current)) removed.push(relative);
    else if (hash(beforeFile) !== hash(current)) {
      changed.push(relative);
      if (relative.replaceAll('\\', '/').includes('/resources/')) changedResources.push(relative);
    }
  }
  for (const file of walk(sourceRoot)) {
    const relative = path.relative(root, file);
    if (!fs.existsSync(path.join(baseline, relative))) added.push(relative);
  }
}
const poms = ['pom.xml', ...modules.map(m => 'miroir-' + m + '/pom.xml')].map(file => ({ file, unchanged: hash(path.join(root, file)) === hash(path.join(baseline, file)) }));
const summary = {
  javaSources: inventory.length,
  byLayer: Object.fromEntries(modules.map(layer => [layer, inventory.filter(f => f.layer === layer).length])),
  applicationDirectDocumentWrites: [...new Set(directWrites)].length,
  applicationOuterLayerReferences: outerReferences.length,
  routeAnnotationsUnchanged: routeChanges.length === 0,
  allSixPomsUnchanged: poms.every(p => p.unchanged),
  resourceDefinitionsUnchanged: changedResources.length === 0,
  sourceFilesRemoved: removed.length
};
const violations = [...new Set(directWrites), ...outerReferences, ...routeChanges, ...changedResources, ...removed, ...poms.filter(p => !p.unchanged).map(p => p.file)];
const report = { at: new Date().toISOString(), baseline: path.relative(root, baseline), summary, inventory, changes: { added, changed, removed }, poms, changedResources, routeChanges, violations, limits: 'Static inventory and boundary checks, supplemented by domain/repository tests, HTTP parity and browser regression; not a formal proof of every business branch.' };
fs.mkdirSync(path.join(root, 'work'), { recursive: true });
fs.writeFileSync(path.join(root, 'work/full-ddd-audit.json'), JSON.stringify(report, null, 2));
console.log(JSON.stringify(summary, null, 2));
if (violations.length) process.exitCode = 1;
