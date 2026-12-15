process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const fs=require('fs'),path=require('path'),assert=require('assert/strict');
const {MongoClient}=require('module').createRequire(path.resolve('backend/package.json'))('mongodb');
(async()=>{const s=JSON.parse(fs.readFileSync('../miroir-java/work/test-state.json'));assert(s.uri.startsWith('mongodb://127.0.0.1:27029/')&&s.dbName.endsWith('_java'));const c=new MongoClient(s.uri);await c.connect();const checks=[];
try{const db=c.db(s.dbName),main=JSON.parse(fs.readFileSync('../miroir-java/work/e2e/results.json'));
assert.equal((await db.collection('orders').findOne({id:main.orders.first})).orderStatus,'cancelled');
assert.equal((await db.collection('orders').findOne({id:main.orders.second})).orderStatus,'delivered');
assert.equal((await db.collection('order_returns').findOne({orderId:main.orders.second})).status,'refunded');checks.push('Cash order cancellation and delivered return state persisted');
const product=await db.collection('products').findOne({id:'e2e-top'});assert.equal(product.variants.find(v=>v.id==='e2e-top-M').stockQuantity,9);checks.push('Net inventory matches checkout cancellation return and bank order');
const task=await db.collection('billing_tryon_tasks').findOne({taskId:/^java-e2e-task-/},{sort:{createdAt:-1}});assert(task);assert.equal(task.settledCount,1);assert.equal(task.productId,'e2e-dress');assert.equal(task.userId,'e2e-user-customer');checks.push('Browser try-on produced a settled billing task for the expected actor/product');
const before=await db.collection('billing_cycles').findOne({id:task.cycleId});assert(before);
for(let i=0;i<3;i++){let r=await fetch('http://127.0.0.1:5001/api/tryon/'+encodeURIComponent(task.taskId));assert.equal(r.status,200);let body=await r.json();assert.equal(body.success,true);assert.equal(body.code,200);assert.equal(body.result.status,'completed');}
const after=await db.collection('billing_cycles').findOne({id:task.cycleId});assert.equal(after.usedTryOns,before.usedTryOns);assert.equal((await db.collection('billing_tryon_tasks').findOne({taskId:task.taskId})).settledCount,1);checks.push('Repeated try-on polling never double-counts usage');
fs.writeFileSync('../miroir-java/work/e2e/data-checks.json',JSON.stringify({checks,database:s.dbName},null,2));console.log('PASS',checks.join('\nPASS '));
}finally{await c.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
