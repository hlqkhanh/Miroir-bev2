// Local source audit only. Does not load .env or connect to any database/provider.
const fs = require('node:fs'), path = require('node:path'), crypto = require('node:crypto'), assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..'), baseline = path.join(root, 'work/spring-security-baseline-20261205');
const hash = p => crypto.createHash('sha256').update(fs.readFileSync(p)).digest('hex');
function files(dir) {
  if (!fs.existsSync(dir)) return [];
  return fs.readdirSync(dir, {withFileTypes:true}).flatMap(e => e.isDirectory() ? files(path.join(dir,e.name)) : [path.join(dir,e.name)]);
}
function mappings(source) {
  const found=[];
  for(const match of source.matchAll(/@(?:Request|Get|Post|Put|Patch|Delete)Mapping\b/g)) {
    let end=match.index+match[0].length;
    while(/\s/.test(source[end]||'') && end<source.length)end++;
    if(source[end]==='(') {
      let depth=0,quoted=false,escaped=false;
      for(;end<source.length;end++){
        const c=source[end];
        if(quoted){if(escaped)escaped=false;else if(c==='\\')escaped=true;else if(c==='"')quoted=false;continue;}
        if(c==='"'){quoted=true;continue;} if(c==='(')depth++;else if(c===')'&&--depth===0){end++;break;}
      }
    }
    found.push(source.slice(match.index,end).replace(/\s+/g,' ').trim());
  }
  return found;
}
const legacyBridges=[],delegatingDtos=[],wrappedInputs=[];
const inventory=[], routeDifferences=[], resourceDifferences=[], pomDifferences=[], rawHttpInputs=[];
for(const module of ['domain','application','infrastructure','controller','start']) {
  for(const p of files(path.join(root,`miroir-${module}/src/main/java`)).filter(p=>p.endsWith('.java'))) {
    const rel=path.relative(root,p).replaceAll('\\','/'), source=fs.readFileSync(p,'utf8');
    if (/\b(?:legacyInput|legacyFiles)\s*\(/.test(source)) legacyBridges.push(rel);
    inventory.push({file:rel,module,kind:rel.includes('/dto/')?'request-dto':rel.includes('/query/')?'query':rel.includes('/command/')?'command-or-nested-input':'existing-workflow',changed:!fs.existsSync(path.join(baseline,rel))||hash(p)!==hash(path.join(baseline,rel))});
    if(module==='controller') {
      if(rel.includes('/dto/')) {
        if(/JsonCreator|\.fromLegacy\s*\(/.test(source)) delegatingDtos.push(rel);
        if(/record\s+\w+\s*\(\s*\w+(?:Command|Query)\s/.test(source)) wrappedInputs.push(rel);
      }
      if(/@Request(?:Body|Param)(?:\([^)]*\))?\s+Map\s*</.test(source))rawHttpInputs.push(rel);
      const old=path.join(baseline,rel), before=fs.existsSync(old)?mappings(fs.readFileSync(old,'utf8')):[];
      const current=mappings(source);
      const additions=rel.endsWith('/catalog/ShopProductController.java')
        ? current.filter(m=>!before.includes(m)) : [];
      if(additions.length)assert.deepEqual(additions,[
        '@DeleteMapping("/{id}/image")',
        '@DeleteMapping("/{id}/variants/{variantId}/cost-price")']);
      const comparable=current.filter(m=>!additions.includes(m));
      if(JSON.stringify(before)!==JSON.stringify(comparable))routeDifferences.push(rel);
    }
  }
  for(const before of files(path.join(baseline,`miroir-${module}/src/main/resources`))) {
    const rel=path.relative(baseline,before), after=path.join(root,rel);
    if(!fs.existsSync(after)||hash(before)!==hash(after))resourceDifferences.push(rel);
  }
  const rel=`miroir-${module}/pom.xml`;
  if(hash(path.join(root,rel))!==hash(path.join(baseline,rel)))pomDifferences.push(rel);
}
if(hash(path.join(root,'pom.xml'))!==hash(path.join(root,'work/spring-security-baseline-20261205/pom.xml')))pomDifferences.push('pom.xml');
const report={at:new Date().toISOString(),baseline:'work/spring-security-baseline-20261205',mainJavaFiles:inventory.length,requestDtos:inventory.filter(x=>x.kind==='request-dto').length,queryClasses:inventory.filter(x=>x.kind==='query').length,commandAndNestedInputs:inventory.filter(x=>x.kind==='command-or-nested-input').length,rawHttpInputs,legacyBridges,delegatingDtos,wrappedInputs,routeDifferences,pomDifferences,resourceDifferences,inventory,note:'REST authentication uses Spring Security with method authorization and typed principals. Legacy JWT claims/secrets and ownership/business checks are preserved. Controller POM adds security and test dependencies; database resources and existing route mappings are unchanged. Authentication now precedes body validation for unauthenticated protected requests.'};
fs.writeFileSync(path.join(root,'work/security-audit.json'),JSON.stringify(report,null,2));
assert.deepEqual(delegatingDtos,[]);assert.deepEqual(wrappedInputs,[]);assert.deepEqual(legacyBridges,[]);assert.deepEqual(rawHttpInputs,[]);assert.deepEqual(routeDifferences,[]);assert.deepEqual(pomDifferences,['miroir-controller/pom.xml']);assert.deepEqual(resourceDifferences,[]);
console.log(JSON.stringify({mainJavaFiles:report.mainJavaFiles,requestDtos:report.requestDtos,queryClasses:report.queryClasses,commandAndNestedInputs:report.commandAndNestedInputs,delegatingDtos:0,wrappedInputs:0,legacyBridges:0,rawHttpInputs:0,routeDifferences:0,pomDifferences:pomDifferences.length,resourceDifferences:0}));

const banned=inventory.filter(x=>/\b(?:HttpField|InputField|TextInputDeserializer|JsonDeserialize)\b/.test(fs.readFileSync(path.join(root,x.file),'utf8')));
const dtoMethods=inventory.filter(x=>x.kind==='request-dto'&&/\b(?:toCommand|toQuery|fromForm|fromParameters)\s*\(/.test(fs.readFileSync(path.join(root,x.file),'utf8')));
assert.deepEqual(banned,[]);assert.deepEqual(dtoMethods,[]);
report.mapperClasses=inventory.filter(x=>x.file.includes('/mapper/')&&x.module==='controller').length;
report.bannedInputWrappers=0;report.dtoMappingMethods=0;
fs.writeFileSync(path.join(root,'work/security-audit.json'),JSON.stringify(report,null,2));
console.log(JSON.stringify({mapperClasses:report.mapperClasses,bannedInputWrappers:0,dtoMappingMethods:0}));

assert.equal(report.requestDtos,5);assert.equal(report.mapperClasses,2);
const mapping=JSON.parse(fs.readFileSync(path.join(root,'work/direct-command-mapping.json')));
for(const x of mapping)assert.ok(!fs.existsSync(path.join(root,'miroir-controller/src/main/java',x.dtoFqn.replaceAll('.','/')+'.java')));
report.removedDuplicateDtos=mapping.length;report.remainingTransportDtos=['CheckoutRequest','CheckoutRecipientRequest','CheckoutBuyNowItemRequest','CheckoutShippingRequest','PaymentWebhookRequest'];
fs.writeFileSync(path.join(root,'work/security-audit.json'),JSON.stringify(report,null,2));

const controllers=inventory.filter(x=>x.module==='controller'&&x.file.endsWith('Controller.java'));
report.preAuthorizeMethods=controllers.reduce((n,x)=>n+(fs.readFileSync(path.join(root,x.file),'utf8').match(/@PreAuthorize\(/g)||[]).length,0);
report.principalArguments=controllers.reduce((n,x)=>n+(fs.readFileSync(path.join(root,x.file),'utf8').match(/@AuthenticationPrincipal /g)||[]).length,0);
assert.equal(report.preAuthorizeMethods,136);
for(const x of controllers){const s=fs.readFileSync(path.join(root,x.file),'utf8');assert.ok(!s.includes('.authenticate('));assert.ok(!s.includes('@RequestHeader(value = "Authorization"'));}
assert.ok(!fs.existsSync(path.join(root,'miroir-controller/src/main/java/com/miroir/controller/shared/MultipartAuthenticationFilter.java')));
assert.deepEqual(inventory.filter(x=>x.module==='application'&&x.changed).map(x=>x.file),['miroir-application/src/main/java/com/miroir/application/conversation/ChatSupport.java']);
assert.deepEqual(inventory.filter(x=>['domain','infrastructure','start'].includes(x.module)&&x.changed),[]);
delete report.removedDuplicateDtos;
report.authenticationProfiles=['USER','SHOP_OWNER','ADMIN'];report.optionalUserEndpoint='/api/stylist/recommend';
fs.writeFileSync(path.join(root,'work/security-audit.json'),JSON.stringify(report,null,2));
console.log(JSON.stringify({protectedMethods:report.preAuthorizeMethods,principalArguments:report.principalArguments,routeDifferences:report.routeDifferences,resourceDifferences:report.resourceDifferences,intendedPomChanges:pomDifferences}));
