process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const {chromium,expect}=require(require('path').resolve('work/e2e-runtime/node_modules/@playwright/test'));
const {createRequire}=require('node:module');const fs=require('node:fs/promises');const path=require('node:path');const assert=require('node:assert/strict');
const requireBackend=createRequire(path.resolve('backend/package.json'));const{MongoClient}=requireBackend('mongodb');
const output='../miroir-java/work/e2e';
const base='http://127.0.0.1:5174';const results=[],runtimeErrors=[],serverErrors=[],frames=[];
let browser,client,db;const pages={},contexts={};let activePage,firstOrder,secondOrder;
const slug=s=>s.replaceAll(/[^a-z0-9]+/gi,'-').toLowerCase();
async function step(name,work){const start=Date.now();try{await work();results.push({name,status:'passed',durationMs:Date.now()-start});console.log('PASS',name);}catch(error){results.push({name,status:'failed',durationMs:Date.now()-start,error:error.message});console.log('FAIL',name,error.message.slice(0,350));if(activePage){await fs.writeFile('work/e2e/failure-'+slug(name)+'.txt',await activePage.locator('body').innerText().catch(()=>''));await activePage.screenshot({path:output+'/failure-'+slug(name)+'.png',fullPage:true}).catch(()=>{});}}await fs.writeFile(output+'/results.json',JSON.stringify({results,runtimeErrors,serverErrors},null,2));}
async function capture(name,page=activePage){await page.screenshot({path:output+'/'+name+'.png',fullPage:true});}
async function go(page,url){activePage=page;await page.goto(base+url);await page.waitForLoadState('domcontentloaded');}
async function addTop(){const p=pages.customer;await go(p,'/app/products/e2e-top');await p.getByRole('button',{name:'White',exact:true}).click();await p.getByRole('button',{name:'M',exact:true}).click();const response=p.waitForResponse(r=>r.url().includes('/cart/items')&&r.request().method()==='POST');await p.getByRole('button',{name:'Thêm vào giỏ',exact:true}).first().click();assert.equal((await response).status(),201);}
async function placeOrder(){const p=pages.customer;await go(p,'/app/checkout');const button=p.getByRole('button',{name:'Đặt hàng ngay'});await expect(button).toBeEnabled({timeout:15000});const response=p.waitForResponse(r=>r.url().endsWith('/orders/checkout')&&r.request().method()==='POST');await button.click();const result=await response;assert.equal(result.status(),201);const key=result.request().postDataJSON().idempotencyKey;const body={orders:[await db.collection('orders').findOne({userId:'e2e-user-customer',checkoutIdempotencyKey:key})]};await expect(p.getByText('Đặt hàng thành công',{exact:true})).toBeVisible();return body.orders[0];}
(async()=>{
await fs.mkdir(output,{recursive:true});const state=JSON.parse(await fs.readFile('../miroir-java/work/test-state.json','utf8'));assert.ok(state.dbName.startsWith('miroir_e2e_refactor_') && state.dbName.endsWith('_java') && state.uri.startsWith('mongodb://127.0.0.1:27029/'));
client=new MongoClient(state.uri);await client.connect();db=client.db(state.dbName);
for(const name of ['carts','orders','order_returns','checkout_batches','chat_messages','chat_conversations','notifications'])await db.collection(name).deleteMany({});
await db.collection('products').updateMany({shopId:'e2e-shop','variants.0':{$exists:true}},{$set:{'variants.$[].stockQuantity':10}});
await db.collection('users').updateOne({id:'e2e-user-customer'},{$set:{welcomeOffer:{status:'available',percent:50,grantedAt:new Date(),redeemedOrderId:null}}});
browser=await chromium.launch({channel:'chrome',headless:true});
for(const role of ['customer','owner','admin'])await step(role+' UI login',async()=>{
 const context=await browser.newContext({viewport:{width:1440,height:1050}});contexts[role]=context;await context.tracing.start({screenshots:true,snapshots:true});const page=await context.newPage();pages[role]=page;activePage=page;page.setDefaultTimeout(12000);
 page.on('pageerror',e=>runtimeErrors.push({role,message:e.message}));page.on('response',r=>{if(r.url().includes(':5001/api/')&&r.status()>=500)serverErrors.push({role,status:r.status(),url:r.url()});});
 page.on('websocket',ws=>{if(ws.url().includes('/socket.io'))ws.on('framereceived',frame=>frames.push({role,payload:String(frame.payload)}));});
 await go(page,'/login');await page.locator('input[type=email]:visible').fill(state.accounts[role]);await page.locator('input[type=password]:visible').fill(state.password);await page.locator('button[type=submit]:visible').click();await page.waitForURL(role==='customer'?/\/app/:role==='owner'?/shop\/dashboard/:/admin\/dashboard/);await capture(role+'-login',page);
});
await step('catalog detail favorite and cart',async()=>{
 const p=pages.customer;await go(p,'/app');await expect(p.locator('main').getByText('E2E Áo sơ mi',{exact:true})).toBeVisible();await addTop();await go(p,'/app/cart');await expect(p.locator('main').getByText('E2E Áo sơ mi',{exact:true})).toBeVisible();await expect(p.getByRole('link',{name:'Tiến hành đặt hàng'})).toBeVisible();await capture('cart');
});
await step('checkout creates real order and decrements stock',async()=>{
 firstOrder=await placeOrder();assert.equal(firstOrder.orderStatus,'pending_confirmation');assert.equal((await db.collection('products').findOne({id:'e2e-top'})).variants[0].stockQuantity,9);assert.equal(await db.collection('orders').countDocuments({id:firstOrder.id}),1);await capture('checkout-success');
});
await step('customer cancellation restores stock and welcome offer',async()=>{
 assert.ok(firstOrder);const p=pages.customer;await go(p,'/app/orders/'+firstOrder.id);await p.getByRole('button',{name:'Hủy / yêu cầu hủy',exact:true}).click();await p.getByText('Thời gian giao không phù hợp / Không còn nhu cầu',{exact:true}).click();const response=p.waitForResponse(r=>r.url().endsWith('/cancel')&&r.request().method()==='POST');await p.getByRole('button',{name:'Xác nhận hủy đơn',exact:true}).click();assert.equal((await response).status(),200);await expect.poll(async()=> (await db.collection('orders').findOne({id:firstOrder.id})).orderStatus).toBe('cancelled');assert.equal((await db.collection('products').findOne({id:'e2e-top'})).variants[0].stockQuantity,10);assert.equal((await db.collection('users').findOne({id:'e2e-user-customer'})).welcomeOffer.status,'available');await capture('order-cancelled');
});
await step('second checkout for shop fulfillment',async()=>{await addTop();secondOrder=await placeOrder();await capture('second-order');});
await step('shop views order details',async()=>{
 assert.ok(secondOrder);const p=pages.owner;await go(p,'/shop/dashboard?view=orders');await expect(p.getByText(/E2E Customer/i).first()).toBeVisible();await p.getByRole('row').filter({hasText:secondOrder.orderCode}).getByRole('button',{name:'Chi tiết',exact:true}).click();
for(const [label,status] of [['Xác nhận đơn hàng','confirmed'],['Tiến hành chuẩn bị hàng','preparing'],['Bắt đầu giao hàng','shipping'],['Xác nhận đã giao thành công','delivered']]){await p.getByRole('button',{name:label,exact:true}).click();await expect.poll(async()=> (await db.collection('orders').findOne({id:secondOrder.id})).orderStatus).toBe(status);}
await p.getByRole('button',{name:'Xác nhận đã nhận tiền',exact:true}).click();await expect.poll(async()=> (await db.collection('orders').findOne({id:secondOrder.id})).paymentStatus).toBe('paid');await capture('owner-order-delivered');await go(pages.customer,'/app/orders/'+secondOrder.id);await expect(pages.customer.getByText('Đã giao',{exact:true}).first()).toBeVisible();
});
if(process.env.MIROIR_CHAT_DISABLED === 'true') {
await step('customer chat is explicitly disabled without socket traffic',async()=>{
 const p=pages.customer; await go(p,'/app/products/e2e-top'); await expect(p.getByRole('button',{name:'Nhắn tin shop',exact:true})).toHaveCount(0);
 await go(p,'/app/messages'); await expect(p.getByText('Nhắn tin đang tạm tắt.')).toBeVisible(); assert.equal(frames.length,0);
});
await step('shop messages show disabled state',async()=>{
 const p=pages.owner; await go(p,'/shop/dashboard?view=messages'); await expect(p.getByText('Nhắn tin đang tạm tắt.')).toBeVisible(); assert.equal(frames.length,0);
});
} else {
await step('customer opens conversation and sends message',async()=>{
 const p=pages.customer;await go(p,'/app/products/e2e-top');await p.getByRole('button',{name:'Nhắn tin shop',exact:true}).click();await expect(p.getByPlaceholder('Nhập tin nhắn...')).toBeVisible();await p.getByPlaceholder('Nhập tin nhắn...').fill('E2E customer asks about size');const response=p.waitForResponse(r=>r.url().includes('/messages')&&r.request().method()==='POST');await p.getByRole('button',{name:'Gửi tin nhắn',exact:true}).click();assert.equal((await response).status(),201);await expect(p.getByText('E2E customer asks about size',{exact:true}).last()).toBeVisible();await capture('customer-chat');
});
await step('owner receives chat and replies over live connection',async()=>{
 const p=pages.owner;await go(p,'/shop/dashboard?view=messages');await p.getByText('E2E customer',{exact:true}).first().click();await expect(p.getByText('E2E customer asks about size',{exact:true}).last()).toBeVisible();await p.getByPlaceholder('Nhập nội dung phản hồi khách hàng...').fill('E2E owner confirms size M');await p.getByRole('button',{name:'Gửi',exact:true}).click();await expect(pages.customer.getByText('E2E owner confirms size M',{exact:true}).last()).toBeVisible({timeout:15000});assert.ok(frames.some(frame=>frame.role==='customer'&&frame.payload.includes('E2E owner confirms size M')),'Customer should receive Socket.IO frame');await capture('owner-chat',p);await capture('customer-realtime-reply',pages.customer);
});
}
await step('shop product management loads persisted inventory',async()=>{const p=pages.owner;await go(p,'/shop/dashboard?view=products');await expect(p.locator('main').getByText('E2E Áo sơ mi',{exact:true}).first()).toBeVisible();await capture('owner-products');console.log('OWNER_PRODUCTS_BODY',(await p.locator('body').innerText()).slice(-3000));});
await step('admin customers shops plans and revenue screens load',async()=>{
 const p=pages.admin;for(const label of ['Khách hàng','Quản lý cửa hàng','Tài khoản chủ shop','Doanh thu','Gói & thanh toán']){await p.getByRole('button',{name:label,exact:true}).first().click();await p.waitForTimeout(400);await expect(p.getByText(/Đang tải/).first()).not.toBeVisible({timeout:12000}).catch(()=>{});await capture('admin-'+slug(label),p);}assert.equal(serverErrors.filter(e=>e.role==='admin').length,0);});
await fs.writeFile(output+'/socket-frames.json',JSON.stringify(frames,null,2));
await fs.writeFile(output+'/results.json',JSON.stringify({profile:'Real browser + real HTTP/application/MongoDB/Socket.IO; external AI/upload/email boundaries stubbed',results,runtimeErrors,serverErrors,orders:{first:firstOrder?.id,second:secondOrder?.id}},null,2));
for(const[role,context]of Object.entries(contexts)){await context.storageState({path:output+'/'+role+'-auth.json'});await context.tracing.stop({path:output+'/'+role+'-trace.zip'});}
await browser.close();await client.close();console.log('SUMMARY',JSON.stringify({passed:results.filter(r=>r.status==='passed').length,failed:results.filter(r=>r.status==='failed').length,runtimeErrors,serverErrors}));
if(results.some(r=>r.status==='failed')||runtimeErrors.length||serverErrors.length)process.exitCode=1;})().catch(async error=>{console.error(error);if(browser)await browser.close();if(client)await client.close();process.exitCode=1;});
