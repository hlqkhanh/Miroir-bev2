const fs=require('fs'),path=require('path'),assert=require('assert/strict'),http=require('http'),{createRequire}=require('module'),{pathToFileURL}=require('url');
const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir'),req=createRequire(path.join(source,'backend/package.json')),env=req('dotenv').parse(fs.readFileSync(path.join(source,'backend/.env')));Object.assign(process.env,env);
const load=file=>import(pathToFileURL(path.join(source,'backend',file)).href);
(async()=>{const{getMongoDb,closeMongoConnection}=await load('bootstrap/mongo.js');let server;try{
const db=await getMongoDb(),config=await db.collection('shop_shipping_configs').findOne({is_active:true,'credentials.api_token':{$type:'string'}}),user=await db.collection('users').findOne({status:'active'},{projection:{id:1}});
if(!config||!user){console.log('Live shipping skipped: no enabled carrier or active actor');return;}
const token=req('jsonwebtoken').sign({userId:user.id,role:'user'},env.JWT_SECRET,{expiresIn:'5m'}),p=config.pickup_address||{},deliveryAddress={...p,provinceName:p.provinceName||p.province_name,districtName:p.districtName||p.district_name,wardName:p.wardName||p.ward_name,addressLine:p.addressLine||p.address_detail};
const{app}= (await load('app.js')).createHttpApplication();server=http.createServer(app);await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));let values=[];
for(const base of ['http://127.0.0.1:'+server.address().port,'http://127.0.0.1:5003']){const r=await fetch(base+'/api/orders/shipping-rates',{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify({shopId:config.shopId,deliveryAddress,itemsWeight:1000,itemsValue:100000}),signal:AbortSignal.timeout(30000)});values.push({status:r.status,body:await r.json()});}
let parity=true;try{assert.deepStrictEqual(values[1],values[0]);}catch{parity=false;}
const report={provider:config.provider,environment:config.environment,status:values.every(v=>v.status===200)?'passed':'provider-rejected',parity,node:values[0],java:values[1]};
let output=JSON.stringify(report,null,2);for(const secret of [config.credentials.api_token,env.JWT_SECRET])if(secret)output=output.split(secret).join('[REDACTED]');fs.writeFileSync(path.join(root,'work/live-shipping-parity.json'),output);console.log(output);if(!parity)process.exitCode=1;
}finally{if(server){server.closeAllConnections();await new Promise(resolve=>server.close(resolve));}await closeMongoConnection();}})().catch(e=>{console.error('Live shipping read-only check failed: '+e.name);process.exitCode=1;});
