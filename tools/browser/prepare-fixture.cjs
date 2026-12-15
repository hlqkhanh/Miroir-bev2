process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const fs=require('fs'),path=require('path'),assert=require('assert/strict');
const {MongoClient}=require('module').createRequire(path.resolve('backend/package.json'))('mongodb');
const assetOrigin=process.env.MIROIR_TEST_ASSET_ORIGIN||'http://127.0.0.1:5174';
(async()=>{const file='../miroir-java/work/test-state.json',state=JSON.parse(fs.readFileSync(file));assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
const client=new MongoClient(state.uri);await client.connect();try{let db=client.db(state.dbName);
// Only the named product created by this browser suite, in the guarded local fixture.
await db.collection('products').deleteMany({shopId:'e2e-shop',name:'E2E New Product'});
await db.collection('products').updateMany({shopId:'e2e-shop',imageUrl:/^http:\/\/127\.0\.0\.1:517[34]\//},{$set:{imageUrl:assetOrigin+'/discover-1.png'}});
await db.collection('users').updateOne({id:'e2e-user-customer'},{$set:{favoriteProductIds:[]}});
state.image=assetOrigin+'/discover-1.png';state.frontend='http://127.0.0.1:5174';state.backend='http://127.0.0.1:5001';fs.writeFileSync(file,JSON.stringify(state,null,2));
console.log('Prepared only the isolated Java browser fixture');}finally{await client.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
