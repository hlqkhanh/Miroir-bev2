process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const {chromium,expect}=require(require('path').resolve('work/e2e-runtime/node_modules/@playwright/test'));
const fs=require('fs/promises'),path=require('path'),assert=require('assert/strict');
const {MongoClient}=require('module').createRequire(path.resolve('backend/package.json'))('mongodb');
const out='../miroir-java/work/e2e',base='http://127.0.0.1:5174',results=[],errors=[];
let browser,client,db,customer,owner,order;
async function step(name,work){await work();results.push({name,status:'passed'});console.log('PASS',name);await fs.writeFile(out+'/bank-results.json',JSON.stringify({results,errors},null,2));}
async function openOwnerOrder(){await owner.goto(base+'/shop/dashboard?view=orders');await owner.getByRole('row').filter({hasText:order.orderCode}).getByRole('button',{name:'Chi tiết',exact:true}).click();}
(async()=>{
 const state=JSON.parse(await fs.readFile('../miroir-java/work/test-state.json'));assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
 client=new MongoClient(state.uri);await client.connect();db=client.db(state.dbName);
 await db.collection('shops').updateOne({id:'e2e-shop'},{$set:{paymentSettings:{bankTransferEnabled:true,bankName:'Local E2E Bank',accountNumber:'00000000',accountHolder:'E2E Owner',qrImageUrl:state.image}}});
 browser=await chromium.launch({channel:'chrome',headless:true});
 for(const role of ['customer','owner']){const ctx=await browser.newContext({storageState:out+'/'+role+'-auth.json',viewport:{width:1440,height:1050}});await ctx.tracing.start({screenshots:true,snapshots:true});const page=await ctx.newPage();page.setDefaultTimeout(12000);page.on('pageerror',e=>errors.push({role,message:e.message}));page.on('response',r=>{if(r.url().includes(':5001/api/')&&r.status()>=500)errors.push({role,status:r.status(),url:r.url()});});if(role==='customer')customer=page;else owner=page;}
 await step('bank checkout snapshots payment settings and decrements inventory',async()=>{
  const stock=(await db.collection('products').findOne({id:'e2e-top'})).variants.find(v=>v.id==='e2e-top-M').stockQuantity;
  await customer.goto(base+'/app/products/e2e-top');await customer.getByRole('button',{name:'White',exact:true}).click();await customer.getByRole('button',{name:'M',exact:true}).click();
  let add=customer.waitForResponse(r=>r.url().includes('/cart/items')&&r.request().method()==='POST');await customer.getByRole('button',{name:'Thêm vào giỏ',exact:true}).first().click();assert.equal((await add).status(),201);
  await customer.goto(base+'/app/checkout');await customer.getByText('Chuyển khoản',{exact:true}).click();
  const checkout=customer.waitForResponse(r=>r.url().endsWith('/orders/checkout')&&r.request().method()==='POST');await customer.getByRole('button',{name:'Đặt hàng ngay',exact:true}).click();let response=await checkout;assert.equal(response.status(),201);const key=response.request().postDataJSON().idempotencyKey;
  order=await db.collection('orders').findOne({userId:'e2e-user-customer',checkoutIdempotencyKey:key});await expect(customer.getByText('Đặt hàng thành công',{exact:true})).toBeVisible();assert.equal(order.paymentMethod,'bank_transfer');assert.equal(order.paymentStatus,'awaiting_transfer');assert.equal(order.paymentSnapshot.bankName,'Local E2E Bank');
  assert.equal((await db.collection('products').findOne({id:'e2e-top'})).variants.find(v=>v.id==='e2e-top-M').stockQuantity,stock-1);
 });
 await step('customer uploads transfer proof and requests verification',async()=>{
  await customer.goto(base+'/app/orders/'+order.id,{waitUntil:'domcontentloaded'});await customer.locator('input[type=file]').setInputFiles('frontend/public/discover-1.png');await customer.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).click();
  await expect.poll(async()=>(await db.collection('orders').findOne({id:order.id})).paymentStatus).toBe('pending_verification');
 });
 await step('owner rejects transfer proof with a reason',async()=>{
  await openOwnerOrder();owner.once('dialog',dialog=>dialog.accept('E2E please upload clearer proof'));await owner.getByRole('button',{name:'Từ chối biên lai',exact:true}).click();
  await expect.poll(async()=>(await db.collection('orders').findOne({id:order.id})).paymentStatus).toBe('awaiting_transfer');
 });
 await step('customer resubmits and owner confirms paid',async()=>{
  await customer.reload();await customer.locator('input[type=file]').setInputFiles('frontend/public/discover-1.png');await customer.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).click();
  await expect.poll(async()=>(await db.collection('orders').findOne({id:order.id})).paymentStatus).toBe('pending_verification');
  await openOwnerOrder();await owner.getByRole('button',{name:'Xác nhận đã nhận tiền',exact:true}).click();await expect.poll(async()=>(await db.collection('orders').findOne({id:order.id})).paymentStatus).toBe('paid');
 });
 await step('customer reloads persisted paid status',async()=>{await customer.reload();await expect(customer.locator('main').getByText('Đã thanh toán',{exact:true}).first()).toBeVisible();await customer.screenshot({path:out+'/bank-customer-paid.png',fullPage:true});await owner.screenshot({path:out+'/bank-owner-paid.png',fullPage:true});assert.equal(errors.length,0,JSON.stringify(errors));});
})().catch(async e=>{results.push({name:'bank transfer flow',status:'failed',error:e.message});console.error(e);if(customer)await customer.screenshot({path:out+'/bank-failure.png',fullPage:true}).catch(()=>{});if(owner)await fs.writeFile(out+'/bank-owner-failure.txt',await owner.locator('body').innerText().catch(()=>''));process.exitCode=1;}).finally(async()=>{await fs.writeFile(out+'/bank-results.json',JSON.stringify({results,errors},null,2));if(browser){for(const [i,ctx]of browser.contexts().entries())await ctx.tracing.stop({path:out+'/bank-'+i+'-trace.zip'}).catch(()=>{});await browser.close();}await client?.close();console.log('SUMMARY',JSON.stringify({passed:results.filter(r=>r.status==='passed').length,failed:results.filter(r=>r.status==='failed').length,errors}));});
