const fs=require('fs'),path=require('path'),{createRequire}=require('module'),{pathToFileURL}=require('url');
const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir'),req=createRequire(path.join(source,'backend/package.json'));
Object.assign(process.env,req('dotenv').parse(fs.readFileSync(path.join(source,'backend/.env'))));
const load=file=>import(pathToFileURL(path.join(source,'backend',file)).href);
(async()=>{const {getMongoDb,closeMongoConnection}=await load('bootstrap/mongo.js');try{
const {retrieveStylistContext}=await load('modules/styling/public/retrieval.js'),{isSubscriptionActive,isGrowthPlan}=await load('modules/billing/public/subscription.js');
const db=await getMongoDb(),owners=await db.collection('shop_owners').find({status:'active'}).toArray(),eligible=owners.filter(o=>isSubscriptionActive(o.subscription)&&!o.subscription?.suspendedAt&&isGrowthPlan(o.subscription?.planCode));
const sample=await db.collection('products').findOne({'embedding.0':{$exists:true}},{projection:{embedding:1}});let cases=[];
for(const gender of['','female','male']){const result=await retrieveStylistContext({db,request:{prompt:'Casual shirt and pants for office',gender,budget:{max:1000000},desiredOutfitCount:5},memory:{},embed:async()=>sample.embedding});cases.push({gender,productCount:result.products.length,retrievalMode:result.retrievalMode});}
const shippingConfigs=await db.collection('shop_shipping_configs').find({}).toArray();
const report={activeOwners:owners.length,activePaidOwners:owners.filter(o=>isSubscriptionActive(o.subscription)&&!o.subscription?.suspendedAt).length,eligibleGrowthOwners:eligible.length,expiredSubscriptions:owners.filter(o=>o.subscription?.expiresAt&&new Date(o.subscription.expiresAt)<=new Date()).length,activeShops:await db.collection('shops').countDocuments({status:'active'}),shippingConfigs:shippingConfigs.map(c=>({provider:c.provider,enabled:!!c.is_active,hasToken:!!c.credentials?.api_token,environment:c.environment})),cases,embeddingSource:'Existing Atlas embedding; Gemini was explicitly skipped'};
fs.writeFileSync(path.join(root,'work/live-node-atlas.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report,null,2));
}finally{await closeMongoConnection();}})().catch(e=>{console.error(e.name+': Atlas reference failed; inspect the code or sanitized provider report');process.exitCode=1;});
