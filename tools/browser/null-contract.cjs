process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname,'../../../miroir'));
const path=require('path'),fs=require('fs'),assert=require('assert/strict');
const {chromium,expect}=require(path.resolve('work/e2e-runtime/node_modules/@playwright/test'));
const {MongoClient}=require('module').createRequire(path.resolve('backend/package.json'))('mongodb');
const out='../miroir-java/work/e2e',base='http://127.0.0.1:5174';
(async()=>{
 const state=JSON.parse(fs.readFileSync('../miroir-java/work/test-state.json'));
 assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
 const client=new MongoClient(state.uri);await client.connect();let browser;
 const results=[];
 try {
  const db=client.db(state.dbName);const product=await db.collection('products').findOne({name:'E2E New Product'});assert(product);
  browser=await chromium.launch({channel:'chrome',headless:true});const context=await browser.newContext({storageState:out+'/owner-auth.json'});
  const page=await context.newPage();await page.goto(base+'/shop/products/'+product.id);
  const token=await page.evaluate(()=>localStorage.getItem('miroir_shop_owner_token'));const headers={Authorization:'Bearer '+token};
  function auth(role,key) {const saved=JSON.parse(fs.readFileSync(out+'/'+role+'-auth.json'));return {Authorization:'Bearer '+saved.origins.flatMap(o=>o.localStorage).find(v=>v.name===key).value};}
  const customerHeaders=auth('customer','miroir_user_token');
  let current=await page.request.get(base+'/api/user-auth/me',{headers:customerHeaders});const profile=(await current.json()).user.profile;
  current=await page.request.put(base+'/api/users/me/profile',{headers:customerHeaders,data:{fitConsent:null,stylePreferences:null,bodyShape:null,measurements:null}});
  assert.equal(current.status(),200,await current.text());assert.deepEqual((await current.json()).user.profile,profile);
  results.push({name:'Profile null retains consent preferences and measurements',status:'passed'});
  const adminHeaders=auth('admin','miroir_admin_token');
  current=await page.request.get(base+'/api/admin/payment-plans',{headers:adminHeaders});const plan=(await current.json()).plans.find(p=>p.code==='STARTER_A');
  current=await page.request.put(base+'/api/admin/payment-plans/STARTER_A',{headers:adminHeaders,data:{amount:null,name:null,features:null}});
  assert.equal(current.status(),200,await current.text());assert.deepEqual((await current.json()).plan,plan);
  results.push({name:'Plan null retains configured amount name and features',status:'passed'});
  const shippingFilter={shopId:product.shopId,provider:'GHN'},savedShipping=await db.collection('shop_shipping_configs').findOne(shippingFilter);
  try {
   current=await page.request.put(base+'/api/shipping-configs/me/GHN',{headers,data:{is_active:true,environment:'PRODUCTION',credentials:{client_id:'local-client',api_token:'local-token'},pickup_address:{province_name:'City',district_name:'District',ward_name:'Ward',address_detail:'Test',phone:'0901234567'}}});
   assert.equal(current.status(),200,await current.text());
   current=await page.request.put(base+'/api/shipping-configs/me/GHN',{headers,data:{is_active:null,environment:null,credentials:null,pickup_address:null}});
   assert.equal(current.status(),200,await current.text());const config=(await current.json()).data;
   assert.equal(config.is_active,true);assert.equal(config.environment,'PRODUCTION');assert.equal(config.credentials.client_id,'local-client');
   results.push({name:'Shipping null retains active state environment pickup and credentials',status:'passed'});
  } finally {if(savedShipping)await db.collection('shop_shipping_configs').replaceOne(shippingFilter,savedShipping,{upsert:true});else await db.collection('shop_shipping_configs').deleteOne(shippingFilter);}
  const before=await db.collection('products').findOne({id:product.id});
  let response=await page.request.put(base+'/api/shop-products/'+product.id,{headers,data:{name:null,price:null,description:null,styleTags:null,variants:null}});
  assert.equal(response.status(),200,await response.text());let after=await db.collection('products').findOne({id:product.id});
  for(const key of ['name','price','description','styleTags','variants']) assert.deepEqual(after[key],before[key],key);
  results.push({name:'HTTP null and missing retain product fields',status:'passed'});
  response=await page.request.put(base+'/api/shop-products/'+product.id,{headers,data:{variants:[{id:before.variants[0].id,stockQuantity:null,costPrice:null,active:null}]}});
  assert.equal(response.status(),200,await response.text());after=await db.collection('products').findOne({id:product.id});assert.deepEqual(after.variants,before.variants);
  results.push({name:'Nested variant null keeps SKU inventory active state and cost',status:'passed'});
  response=await page.request.put(base+'/api/shop-products/'+product.id,{headers,data:{description:'',styleTags:[],price:0}});
  assert.equal(response.status(),200,await response.text());after=await db.collection('products').findOne({id:product.id});assert.equal(after.description,'');assert.deepEqual(after.styleTags,[]);assert.equal(after.price,0);
  results.push({name:'Empty text lists and zero apply explicitly',status:'passed'});
  await db.collection('products').updateOne({id:product.id},{$set:{'variants.0.costPrice':111}});
  await page.reload();await page.getByPlaceholder('Chưa có giá vốn').first().fill('');
  const costResponse=page.waitForResponse(r=>r.request().method()==='DELETE'&&r.url().includes('/cost-price'));
  await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).first().click();assert.equal((await costResponse).status(),200);
  await expect.poll(async()=> (await db.collection('products').findOne({id:product.id})).variants[0].costPrice).toBe(null);
  results.push({name:'Frontend clears existing cost through explicit DELETE',status:'passed'});
  await page.reload();await page.getByRole('button',{name:'Xóa ảnh khi lưu',exact:true}).click();
  const imageResponse=page.waitForResponse(r=>r.request().method()==='DELETE'&&r.url().endsWith('/image'));
  await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).first().click();assert.equal((await imageResponse).status(),200);
  await expect.poll(async()=> (await db.collection('products').findOne({id:product.id})).imageUrl).toBe('');
  after=await db.collection('products').findOne({id:product.id});assert.equal(after.variants[0].stockQuantity,before.variants[0].stockQuantity);
  response=await page.request.delete(base+'/api/shop-products/'+product.id+'/image');assert.equal(response.status(),401);
  results.push({name:'Frontend explicit image removal preserves inventory and requires authentication',status:'passed'});
  fs.writeFileSync(out+'/null-contract-results.json',JSON.stringify({results,errors:[]},null,2));
  for(const result of results)console.log('PASS',result.name);
 }finally {await browser?.close();await client.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
