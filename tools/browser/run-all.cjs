const fs=require('fs'),path=require('path'),assert=require('assert/strict'),{spawnSync}=require('child_process');
const source=process.env.MIROIR_NODE_SOURCE||path.resolve(__dirname,'../../../miroir');
const root=path.resolve(__dirname,'../..'),output=path.join(root,'work/e2e');
const suites=[['main','results.json'],['extra','extra-results.json'],['lifecycle','lifecycle-results.json'],['accounts','accounts-results.json'],['bank','bank-results.json']];
(async()=>{
 const state=JSON.parse(fs.readFileSync(path.join(root,'work/test-state.json')));assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
 for(const url of ['http://127.0.0.1:5174','http://127.0.0.1:5001/api/health']){const r=await fetch(url,{signal:AbortSignal.timeout(5000)});assert(r.ok,'Service unavailable: '+url);}
 fs.mkdirSync(output,{recursive:true});
 const run=file=>{let r=spawnSync(process.execPath,[path.join(__dirname,file+'.cjs')],{cwd:source,stdio:'inherit',timeout:180000});if(r.error)throw r.error;assert.equal(r.status,0,'Failed runner: '+file);};
 run('prepare-fixture');
 for(const [name] of suites)run(name);
 run('verify-data');
 const summary={at:new Date().toISOString(),frontend:'http://127.0.0.1:5174',backend:'http://127.0.0.1:5001',database:state.dbName,providerMode:'Local external HTTP fixtures; native Java workflows and MongoDB',suites:suites.map(([name,file])=>{const report=JSON.parse(fs.readFileSync(path.join(output,file)));return{name,passed:report.results.filter(r=>r.status==='passed').length,failed:report.results.filter(r=>r.status!=='passed').length,errors:report.errors||[...(report.runtimeErrors||[]),...(report.serverErrors||[])]};})};
 fs.writeFileSync(path.join(output,'summary.json'),JSON.stringify(summary,null,2));
 assert(summary.suites.every(s=>s.failed===0&&s.errors.length===0));
 console.log('BROWSER SUMMARY',summary.suites.reduce((n,s)=>n+s.passed,0),'checks passed');
})().catch(e=>{console.error(e);process.exitCode=1;});
