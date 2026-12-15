const fs=require('fs'),path=require('path'),assert=require('assert/strict'),http=require('http'),{createRequire}=require('module'),{pathToFileURL}=require('url');
const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir'),req=createRequire(path.join(source,'backend/package.json'));
Object.assign(process.env,req('dotenv').parse(fs.readFileSync(path.join(source,'backend/.env'))));
const load=file=>import(pathToFileURL(path.join(source,'backend',file)).href);
(async()=>{let server;const{closeMongoConnection}=await load('bootstrap/mongo.js');let results=[];
try{const{createHttpApplication}=await load('app.js');const{app}=createHttpApplication();server=http.createServer(app);await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
const state=JSON.parse(fs.readFileSync(path.join(root,'work/live-provider-state.json')));
const routes=['/health','/catalog/products?limit=5','/catalog/products?limit=5&gender=female','/catalog/products?limit=5&gender=male','/catalog/products?limit=5&sort=price_asc','/catalog/products?limit=5&search=shirt','/catalog/outfits','/payments/plans','/locations/v2/provinces'];
if(state.piapiTaskId)routes.push('/tryon/'+state.piapiTaskId);
for(const route of routes){
let values=[];try{for(const base of['http://127.0.0.1:'+server.address().port,'http://127.0.0.1:5003']){let r=await fetch(base+'/api'+route,{signal:AbortSignal.timeout(30000)});let body=await r.json();if(route.startsWith('/tryon/'))delete body.raw;values.push({status:r.status,body});}assert.deepStrictEqual(values[1],values[0]);assert.equal(values[1].status,200);results.push({route,status:'passed',productCount:values[1].body.products?.length});console.log('LIVE PARITY PASS',route);}
catch(e){results.push({route,status:'failed',nodeStatus:values[0]?.status,javaStatus:values[1]?.status,error:e.message.slice(0,1500)});console.log('LIVE PARITY FAIL',route);}
}
fs.writeFileSync(path.join(root,'work/live-http-parity.json'),JSON.stringify(results,null,2));if(results.some(r=>r.status==='failed'))process.exitCode=1;
}finally{if(server){server.closeAllConnections();await new Promise(resolve=>server.close(resolve));}await closeMongoConnection();}})().catch(e=>{console.error(e.name+': live HTTP comparison failed; no secret-bearing request printed');process.exitCode=1;});
