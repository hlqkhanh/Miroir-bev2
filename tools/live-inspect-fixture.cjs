const fs=require('fs'),path=require('path'),{createRequire}=require('module');const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir'),req=createRequire(path.join(source,'backend/package.json'));
const env=req('dotenv').parse(fs.readFileSync(path.join(source,'backend/.env'))),{MongoClient}=req('mongodb');
(async()=>{const state=JSON.parse(fs.readFileSync(path.join(root,'work/live-provider-state.json'))),client=new MongoClient(env.MONGODB_URI);await client.connect();try{
const product=await client.db(env.MONGODB_DB_NAME).collection('products').findOne({imageUrl:state.garmentUrl},{projection:{name:1,category:1}});console.log({category:product?.category,name:product?.name});
const r=await fetch(state.garmentUrl,{signal:AbortSignal.timeout(30000)});console.log({imageStatus:r.status,type:r.headers.get('content-type')});if(r.ok)fs.writeFileSync(path.join(root,'work/live-garment-image'),Buffer.from(await r.arrayBuffer()));
}finally{await client.close();}})().catch(e=>{console.error('Read-only fixture inspection failed: '+e.name);process.exitCode=1;});
