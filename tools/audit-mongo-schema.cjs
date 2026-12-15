const fs=require('fs'),path=require('path');
const root=path.resolve(__dirname,'..'),legacy=path.resolve(root,'../miroir/backend');
const requireLegacy=require('module').createRequire(path.join(legacy,'package.json'));
const {MongoClient}=requireLegacy('mongodb');
const env=requireLegacy('dotenv').parse(fs.readFileSync(path.join(legacy,'.env')));
const collections={products:['id','createdAt','updatedAt','price'],users:['id','createdAt','updatedAt','profileCompleted','profileSkipped'],
 shop_owners:['id','createdAt','updatedAt','subscription.expiresAt'],shops:['id','createdAt','updatedAt','paymentSettings.bankTransferEnabled'],
 orders:['id','createdAt','updatedAt','expiresAt'],carts:['id','createdAt','updatedAt'],payment_orders:['id','createdAt','updatedAt','orderCode','amount']};
(async()=>{
 if(!env.MONGODB_URI||!env.MONGODB_DB_NAME)throw Error('Legacy Mongo configuration missing');
 const client=new MongoClient(env.MONGODB_URI,{serverSelectionTimeoutMS:15000,maxPoolSize:2});
 try {
  await client.connect();const db=client.db(env.MONGODB_DB_NAME);
  const report={at:new Date().toISOString(),mode:'read-only BSON type counts; no records or credentials logged',collections:{}};
  for(const [name,fields] of Object.entries(collections)){
   const facets=Object.fromEntries(['_id',...fields].map(field=>[field.replaceAll('.','_'),[{$group:{_id:{$type:'$'+field},count:{$sum:1}}},{$sort:{_id:1}}]]));
   report.collections[name]=(await db.collection(name).aggregate([{$facet:facets}]).toArray())[0];
  }
  report.productVariants=await db.collection('products').aggregate([{$unwind:'$variants'},{$group:{_id:{active:{$type:'$variants.active'},stock:{$type:'$variants.stockQuantity'},cost:{$type:'$variants.costPrice'}},count:{$sum:1}}}]).toArray();
  fs.writeFileSync(path.join(root,'work/spring-data-oop-schema-audit.json'),JSON.stringify(report,null,2));
  console.log(JSON.stringify({collections:Object.keys(report.collections).length,report:'work/spring-data-oop-schema-audit.json',mode:report.mode}));
 }finally{await client.close();}
})().catch(error=>{console.error(JSON.stringify({error:error.name,code:error.code||null}));process.exitCode=1;});
