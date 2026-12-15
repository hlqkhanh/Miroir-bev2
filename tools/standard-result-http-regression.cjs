const fs=require('fs'),path=require('path'),assert=require('assert/strict'),crypto=require('crypto'),{spawn}=require('child_process');
const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir');
const {MongoClient}=require('module').createRequire(path.join(source,'backend/package.json'))('mongodb');
const state=JSON.parse(fs.readFileSync(path.join(root,'work/test-state.json')));assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
const output=path.join(root,process.env.MIROIR_PARITY_OUTPUT||'work/standard-result-http');fs.mkdirSync(output,{recursive:true});
const secret='miroir-isolated-e2e-secret-not-for-production';
const adminSecret=secret+'-separate-admin';
const jwtKey=claims=>claims.role==='admin'?adminSecret:secret;
function signed(claims,key=secret){const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');const body=enc({alg:'HS256',typ:'JWT'})+'.'+enc({iat:Math.floor(Date.now()/1000),exp:Math.floor(Date.now()/1000)+3600,...claims});return body+'.'+crypto.createHmac('sha256',key).update(body).digest('base64url');}
function token(claims){const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');const body=enc({alg:'HS256',typ:'JWT'})+'.'+enc({...claims,iat:Math.floor(Date.now()/1000),exp:Math.floor(Date.now()/1000)+3600});return body+'.'+crypto.createHmac('sha256',jwtKey(claims)).update(body).digest('base64url');}
function normalize(v,key=''){
 if(v==null)return v;if(Array.isArray(v))return v.map(x=>normalize(x));if(typeof v==='object')return Object.fromEntries(Object.keys(v).sort().map(k=>[k,normalize(v[k],k)]));
 if(typeof v==='number'&&/orderCode$/i.test(key))return '<payment-order-code>';
 if(typeof v==='string'&&key==='publicId'&&/^e2e-[a-f0-9-]{36}$/i.test(v))return '<generated-media-id>';
 if(typeof v==='string'&&key==='token'&&v.split('.').length===3){const [head,payload,signature]=v.split('.');assert.equal(crypto.createHmac('sha256',jwtKey(JSON.parse(Buffer.from(payload,'base64url').toString()))).update(head+'.'+payload).digest('base64url'),signature);const claims=JSON.parse(Buffer.from(payload,'base64url').toString());return normalize({...claims,iat:'<issued-at>',exp:'<expires-at>'});}
 if(typeof v==='string'&&/\bMIR\d+[A-Z0-9]{4}\b/.test(v))return v.replace(/\bMIR\d+[A-Z0-9]{4}\b/g,'<order-code>');
 if(typeof v==='string'){if(/^\d{4}-\d\d-\d\dT/.test(v))return '<date>';if(/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i.test(v))return '<uuid>';if(/^[a-f0-9]{24}$/i.test(v))return '<bson-id>';if(/^MIR\d+[A-Z0-9]{4}$/.test(v))return '<order-code>';}
 return v;
}
let activeLabel='before'; const rawEnvelopes=[];
function decodeEnvelope(body,name,status){
 if(activeLabel==='before')return body;
 assert.deepEqual(Object.keys(body).sort(),['code','message','result','success'],name+' envelope fields');
 assert.equal(body.code,status,name+' body code must match HTTP status');
 assert.equal(typeof body.success,'boolean',name+' success flag');
 assert.equal(typeof body.message,'string',name+' message');
 const before=JSON.parse(fs.readFileSync(path.join(output,'before.json'))).find(record=>record.name===name);assert(before,'Missing baseline '+name);
 rawEnvelopes.push({name,status,body:normalize(body)});
 const legacy=before.body;const keys=Object.keys(legacy).filter(k=>k!=='success'&&!(k==='message'&&(legacy[k]===null||typeof legacy[k]==='string')));
 const restored={};if(Object.hasOwn(legacy,'success'))restored.success=body.success;
 if(Object.hasOwn(legacy,'message')&&(legacy.message===null||typeof legacy.message==='string'))restored.message=body.message;
 if(keys.length===0)assert.equal(body.result,null,name+' empty payload');
 else if(keys.length===1&&!(body.result&&typeof body.result==='object'&&!Array.isArray(body.result)&&Object.hasOwn(body.result,keys[0])))restored[keys[0]]=body.result;
 else {assert(body.result&&typeof body.result==='object'&&!Array.isArray(body.result),name+' object payload');Object.assign(restored,body.result);}
 return restored;
}
async function start(jar,db,port,label){
 const log=fs.openSync(path.join(output,label+'-server.log'),'w');
 const child=spawn('C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe',['-Xms64m','-Xmx384m','-jar',jar],{cwd:root,windowsHide:true,stdio:['ignore',log,log],env:{...process.env,MONGODB_URI:state.uri,MONGODB_DB_NAME:db,MIROIR_PROFILE:'test',WORKERS_ENABLED:'false',JWT_SECRET:secret,ADMIN_JWT_SECRET:adminSecret,PORT:String(port),SOCKET_ENABLED:'false',MONGO_INITIALIZE_INDEXES:'true',MIROIR_TEST_MAILBOX:path.join(output,label+'-mailbox.json'),GEMINI_API_KEY:'',GROQ_API_KEY:'',PIAPI_KEY:'',RESEND_API_KEY:'',MIROIR_TEST_IMAGE_URL:'http://127.0.0.1:5174/discover-1.png'}});
 for(let i=0;i<100;i++){if(child.exitCode!=null)throw Error(label+' exited; see log');try{const r=await fetch('http://127.0.0.1:'+port+'/api/health',{signal:AbortSignal.timeout(500)});if(r.ok)return child;}catch{}await new Promise(r=>setTimeout(r,150));}child.kill();throw Error(label+' not ready');
}
async function scenarios(base,fixture,db){
 const records=[];const headers={user:token({userId:fixture.user.id,role:'user'}),owner:token({ownerId:fixture.owner.id}),admin:token({adminId:fixture.admin.id,role:'admin'})};
 async function rawCall(name,method,url,body,role='user'){const r=await fetch(base+'/api'+url,{method,headers:{'Content-Type':'application/json',...(role?{Authorization:'Bearer '+headers[role]}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});const data=decodeEnvelope(await r.json(),name,r.status);records.push({name,status:r.status,body:normalize(data)});return data;}
 // Schema probes run from a database checkpoint: a previously rejected coercion may now be valid
 // under standard Jackson, and must not consume the saved cart used by later workflow tests.
 async function call(name,...args) {
   if(!name.startsWith('typed input ')&&!name.startsWith('typed checkout '))return rawCall(name,...args);
   assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&/^miroir_ddd_parity_\d+_(before|after)_java$/.test(db.databaseName));
   const saved=new Map();
   for(const row of await db.listCollections({}, {nameOnly:true}).toArray()) {
     if(!row.name.startsWith('system.'))saved.set(row.name,await db.collection(row.name).find({}).sort({_id:1}).toArray());
   }
   try{return await rawCall(name,...args);}
   finally{
     for(const row of await db.listCollections({}, {nameOnly:true}).toArray()) {
       if(row.name.startsWith('system.'))continue;
       const original=saved.get(row.name)||[],current=await db.collection(row.name).find({}).sort({_id:1}).toArray();
       if(!require('node:util').isDeepStrictEqual(original,current)){
         await db.collection(row.name).deleteMany({});
         if(original.length)await db.collection(row.name).insertMany(original);
       }
     }
   }
 }

 const product=fixture.product,variant=product.variants[0],shop=product.shopId,address=fixture.address.id;
 async function securityCall(name,url,header,method='GET',body) {
   const response=await fetch(base+'/api'+url,{method,headers:{'Content-Type':'application/json',...(header?{Authorization:header}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});
   const data=decodeEnvelope(await response.json(),'security '+name,response.status); records.push({name:'security '+name,status:response.status,body:normalize(data)}); return {status:response.status,body:data};
 }
 const nowSeconds=Math.floor(Date.now()/1000);
 const samples=[['user','/user-auth/me',{userId:fixture.user.id,role:'user'}],['shop','/shop-products',{ownerId:fixture.owner.id}],['admin','/admin-auth/me',{adminId:fixture.admin.id,role:'admin'}]];
 for(const [profile,url,claims] of samples){
   const key=jwtKey(claims),valid=signed(claims,key);
   for(const [kind,header] of [
     ['missing',null],['basic','Basic abc'],['empty','Bearer '],['lowercase scheme','bearer '+valid],
     ['valid','Bearer '+valid],['expired','Bearer '+signed({...claims,exp:nowSeconds-10},key)],
     ['future nbf','Bearer '+signed({...claims,nbf:nowSeconds+3600},key)],
     ['signature tamper','Bearer '+valid.slice(0,-8)+'AAAAAAAA'],
     ['wrong signing key','Bearer '+signed(claims,key===secret?adminSecret:secret)],
     ['extra bearer segment','Bearer '+valid+' ignored'],
     ['user role','Bearer '+signed({userId:fixture.user.id,role:'user'})],
     ['owner role','Bearer '+signed({ownerId:fixture.owner.id})],
     ['admin role','Bearer '+signed({adminId:fixture.admin.id,role:'admin'},adminSecret)]
   ]) await securityCall(profile+' '+kind,url,header);
 }
 for(const [label,header]of [['anonymous',null],['invalid','Bearer bad'],['owner','Bearer '+headers.owner],['user','Bearer '+headers.user]]) {
   await securityCall('public plans '+label,'/payments/plans',header);
   await securityCall('optional stylist '+label,'/stylist/recommend',header,'POST',{prompt:'Security parity fixture'});
 }
 await securityCall('billing empty bearer','/payments/me','Bearer ');
 await securityCall('billing malformed bearer','/payments/me','Basic abc');
 const originalUser=await db.collection('users').findOne({id:fixture.user.id});
 await db.collection('users').updateOne({id:fixture.user.id},{$set:{status:'inactive'}});
 await securityCall('inactive user rejected','/user-auth/me','Bearer '+headers.user);
 await db.collection('users').replaceOne({_id:originalUser._id},originalUser);
 await securityCall('reactivated user accepted','/user-auth/me','Bearer '+headers.user);
 const temporaryId='security-deleted-user';
 await db.collection('users').insertOne({id:temporaryId,email:'security-deleted@example.test',name:'Temporary security user',status:'active'});
 const temporaryToken='Bearer '+signed({userId:temporaryId,role:'user'});
 await securityCall('temporary account accepted','/user-auth/me',temporaryToken);
 await db.collection('users').deleteOne({id:temporaryId});
 await securityCall('deleted account rejected','/user-auth/me',temporaryToken);
 const anotherOwner='security-other-owner',anotherShop='security-other-shop';
 const ownerDoc=await db.collection('shop_owners').findOne({id:fixture.owner.id});
 const shopDoc=await db.collection('shops').findOne({id:product.shopId});
 delete ownerDoc._id;delete shopDoc._id;
 await db.collection('shop_owners').insertOne({...ownerDoc,id:anotherOwner,email:'security-owner@example.test'});
 await db.collection('shops').insertOne({...shopDoc,id:anotherShop,ownerId:anotherOwner,slug:'security-other-shop'});
 await securityCall('other owner cannot read product','/shop-products/'+product.id,'Bearer '+signed({ownerId:anotherOwner}));
 await securityCall('other owner cannot edit product','/shop-products/'+product.id,'Bearer '+signed({ownerId:anotherOwner}),'PUT',{name:'Forbidden cross-shop edit'});
 await db.collection('shops').deleteOne({id:anotherShop});await db.collection('shop_owners').deleteOne({id:anotherOwner});
 const malformedUpload=await fetch(base+'/api/shop-products/import',{method:'POST',headers:{'Content-Type':'multipart/form-data; boundary=broken'},body:'not valid multipart data'});
 records.push({name:'security unauthenticated malformed upload',status:malformedUpload.status,body:normalize(decodeEnvelope(await malformedUpload.json(),'security unauthenticated malformed upload',malformedUpload.status))});

 headers.legacy=token({ownerId:'ddd-legacy-owner'});
 await call('legacy subscription migration','GET','/payments/me',undefined,'legacy');
 await call('legacy subscription repeated read','GET','/payments/me',undefined,'legacy');

 const {id:addressBusinessId,_id:addressBson,userId:addressUser,createdAt:addressCreated,updatedAt:addressUpdated,...addressFields}=fixture.address;
 const addedAddress=await call('address create','POST','/users/me/addresses',{...addressFields,recipientName:'Parity Customer',addressLine:'Parity address',isDefault:true});assert(addedAddress.address?.id,JSON.stringify(addedAddress));
 await call('address edit','PUT','/users/me/addresses/'+addedAddress.address.id,{label:'Parity label'});
 await call('address default switch','PATCH','/users/me/addresses/'+address+'/default',{});
 await call('address remove','DELETE','/users/me/addresses/'+addedAddress.address.id,{});
 await call('shipping activation requires pickup','PUT','/shipping-configs/me/GHN',{is_active:true},'owner');
 await call('shipping empty credentials preserve shape','PUT','/shipping-configs/me/GHN',{is_active:false,credentials:{}},'owner');
 await call('shipping set fake credentials','PUT','/shipping-configs/me/GHN',{is_active:false,credentials:{client_id:'ddd-client',api_token:'ddd-local-test-token'}},'owner');
 await call('shipping masked token update','PUT','/shipping-configs/me/GHN',{is_active:false,credentials:{client_id:'ddd-new-client',api_token:'******oken'}},'owner');
 await call('shipping credential masking','GET','/shipping-configs/me',undefined,'owner');
 await call('shipping pickup activation','PUT','/shipping-configs/me/GHN',{is_active:true,pickup_address:{province_name:'City',district_name:'District',ward_name:'Ward',address_detail:'Test address',phone:'0901234567'}},'owner');
 await call('shipping deactivate before checkout','PUT','/shipping-configs/me/GHN',{is_active:false},'owner');
 await call('favorite add','POST','/users/me/favorites/'+product.id+'/toggle',{});
 await call('favorite remove','POST','/users/me/favorites/'+product.id+'/toggle',{});
 await call('review invalid rating','POST','/catalog/products/'+product.id+'/feedback',{rating:4.5,comment:'Invalid'});
 await call('review create','POST','/catalog/products/'+product.id+'/feedback',{rating:4,comment:'Fits well',fitFeedback:'true_to_size',context:'product'});
 await call('review summary update','POST','/catalog/products/'+product.id+'/feedback',{rating:5,comment:'Second review',context:'unknown'});
 await call('fit observation','POST','/fit/events',{productId:product.id,shopId:shop,variantId:variant.id,type:'opened'});
 await call('fit invalid observation','POST','/fit/events',{type:'invalid'});
 await call('fashion preference feedback','POST','/stylist/feedback',{userId:fixture.user.id,eventType:'liked',productIds:[product.id],reason:'Parity feedback'});
 await call('admin plan fractional price guard','PUT','/admin/payment-plans/STARTER_A',{amount:0.5},'admin');
 await call('admin plan trial guard','PUT','/admin/payment-plans/STARTER_A',{amount:99000,trialEnabled:true},'admin');
 await call('admin plan settings','PUT','/admin/payment-plans/STARTER_A',{amount:99000,trialEnabled:false,name:'Parity Starter',features:['Parity feature']},'admin');
 await call('admin deactivate owner','PATCH','/admin/shop-owners/'+fixture.owner.id+'/deactivate',{},'admin');
 await call('admin approve owner','PATCH','/admin/shop-owners/'+fixture.owner.id+'/approve',{},'admin');
 await call('customer login','POST','/user-auth/login',{email:fixture.user.email,password:state.password},null);
 await call('wrong password','POST','/user-auth/login',{email:fixture.user.email,password:'incorrect'},null);
 await call('owner login','POST','/shop-auth/login',{email:fixture.owner.email,password:state.password},null);
 await call('new customer registration','POST','/user-auth/register',{email:'ddd-parity-new@example.test',name:'Parity user',password:state.password},null);
 await call('duplicate registration','POST','/user-auth/register',{email:'ddd-parity-new@example.test',name:'Parity user',password:state.password},null);
 await call('new owner registration','POST','/shop-auth/register',{email:'ddd-parity-owner@example.test',name:'Parity owner',password:state.password},null);
 for(const [name,method,url,body,role='user'] of [
  ['login missing fields','POST','/user-auth/login',{},null],
  ['login numeric email','POST','/user-auth/login',{email:123,password:null},null],
  ['registration invalid email','POST','/user-auth/register',{email:'bad',name:'Test',password:state.password},null],
  ['registration missing name','POST','/shop-auth/register',{email:'typed-empty@example.test',password:state.password},null],
  ['profile explicit null and false','PUT','/users/me/profile',{height:null,fitConsent:false,stylePreferences:null}],
  ['profile csv and nested measures','PUT','/users/me/profile',{stylePreferences:'casual, elegant',measurements:{height:'171',weight:60},fitConsent:'true'}],
  ['profile invalid measures','PUT','/users/me/profile',{height:'bad',weight:0,shoulder:-1}],
  ['shop partial null contact','PUT','/shops/'+shop,{description:null,contact:{phone:'0901234567',customContact:'keep'}},'owner'],
  ['shop invalid status','PUT','/shops/'+shop,{status:null},'owner'],
  ['unauthenticated product null variant','PUT','/shop-products/'+product.id,{variants:[null]},null],
  ['unauthenticated product create null variant','POST','/shop-products',{variants:[null]},null],
  ['unauthenticated admin null variant','PUT','/admin/products/'+product.id,{variants:[null]},null],
  ['unauthenticated admin create null variant','POST','/admin/shops/'+shop+'/products',{variants:[null]},null],
  ['unauthenticated preview null item','POST','/orders/buy-now/preview',{items:[null]},null],
  ['product null variant','PUT','/shop-products/'+product.id,{variants:[null]},'owner'],
  ['admin product null variant','PUT','/admin/products/'+product.id,{variants:[null]},'admin'],
  ['buy now preview null item','POST','/orders/buy-now/preview',{items:[null]}],
  ['login unknown fields','POST','/user-auth/login',{email:fixture.user.email,password:state.password,ignoredField:{x:true}},null],
  ['profile unknown nested fields','PUT','/users/me/profile',{ignoredField:true,measurements:{height:171,unknownMeasurement:9}}],
  ['product unknown nested fields','PUT','/shop-products/'+product.id,{ignoredField:true,variants:[{id:variant.id,sku:variant.sku,stockQuantity:variant.stockQuantity,unknownVariant:true,fitMeasurements:{chest:104,unknownMeasurement:9}}]},'owner'],
  ['product missing fields','POST','/shop-products',{},'owner'],
  ['product invalid variants','PUT','/shop-products/'+product.id,{variants:{}},'owner'],
  ['product invalid price','PUT','/shop-products/'+product.id,{price:'bad'},'owner'],
  ['product negative stock','PUT','/shop-products/'+product.id,{variants:[{sku:'TYPED',stockQuantity:-1}]},'owner'],
  ['product invalid cost','PUT','/shop-products/'+product.id,{variants:[{sku:'TYPED',stockQuantity:1,costPrice:0.5}]},'owner'],
  ['product invalid measurement','PUT','/shop-products/'+product.id,{variants:[{sku:'TYPED',stockQuantity:1,fitMeasurements:{chest:-1}}]},'owner'],
  ['address partial explicit null','PUT','/users/me/addresses/'+address,{label:null,isDefault:null}],
  ['review string rating','POST','/catalog/products/'+product.id+'/feedback',{rating:'4',comment:'Typed string input',fitFeedback:null,context:'product'}],
  ['review null rating','POST','/catalog/products/'+product.id+'/feedback',{rating:null}],
  ['fit invalid override','POST','/fit/recommendations',{productId:product.id,profileOverride:{height:'bad'},fitPreference:'invalid'}],
  ['fit feedback missing order','POST','/orders/me/missing/fit-feedback',{variantId:variant.id,outcome:'true_to_size'}],
  ['fashion missing event','POST','/stylist/feedback',{userId:fixture.user.id}],
  ['fashion anonymous','POST','/stylist/feedback',{eventType:'liked',productIds:[product.id]}],
  ['stylist missing body','POST','/stylist/recommend',undefined,null],
  ['stylist numeric prompt','POST','/stylist/recommend',{prompt:123},null],
  ['stylist null prompt','POST','/stylist/recommend',{prompt:null,profile:{}},null],
  ['stylist invalid count','POST','/stylist/recommend',{prompt:'test',desiredOutfitCount:'bad'},null],
  ['cart missing quantity default','POST','/users/me/cart/items',{productId:product.id,variantId:variant.id}],
  ['cart clear test item','DELETE','/users/me/cart/items/'+product.id+'/'+variant.id,{}],
  ['cart null quantity','POST','/users/me/cart/items',{productId:product.id,variantId:variant.id,quantity:null}],
  ['admin plan string boolean','PUT','/admin/payment-plans/STARTER_A',{amount:'99000',trialEnabled:'false'},'admin'],
  ['admin customer null identifiers','POST','/admin/customers/delete',{ids:null,emails:null},'admin'],
  ['reset null code','POST','/auth/password-reset/verify',{email:fixture.user.email,otp:null},null],
  ['reset numeric code','POST','/auth/password-reset/verify',{email:fixture.user.email,otp:123456},null],
  ['payment missing auth optional body','POST','/payments/create',undefined,null],
  ['payment trial optional body','POST','/payments/trial',undefined,'owner'],
  ['invalid json root array','POST','/user-auth/login',[],null],
  ['chat null text','POST','/chat/conversations/missing/messages',{text:null,clientMessageId:null}],
  ['chat order requires ownership','POST','/chat/conversations',{orderId:'missing'}],
  ['shop chat missing order','POST','/shop-chat/conversations',{},'owner']
 ]) await call('typed input '+name,method,url,body,role);
 const invalidReturnForm=new FormData();invalidReturnForm.set('items','[null]');invalidReturnForm.set('reason','Test');
 const invalidReturn=await fetch(base+'/api/orders/returns/me/ddd-delivered-order',{method:'POST',headers:{Authorization:'Bearer '+headers.user},body:invalidReturnForm});
 assert.equal(invalidReturn.status,400);records.push({name:'typed multipart null return item',status:invalidReturn.status,body:normalize(decodeEnvelope(await invalidReturn.json(),'typed multipart null return item',invalidReturn.status))});
 for(const [name,url,role]of [
  ['catalog unknown query','/catalog/products?unknownFilter=value&limit=2',null],
  ['catalog repeated params','/catalog/products?limit=bad&limit=2&page=0&search=',null],
  ['catalog price strings','/catalog/products?minPrice=bad&maxPrice=999999&gender=unisex',null],
  ['outfits empty gender','/catalog/outfits?gender=&page=bad&limit=2',null],
  ['product filters','/shop-products?status=&category=Top','owner'],
  ['order filters','/orders/me?status=&paymentStatus=paid','user'],
  ['shop order filters','/shop-orders?status=pending_confirmation','owner'],
  ['chat pagination','/chat/conversations?limit=bad&cursor=invalid','user'],
  ['admin owner default filter','/admin/shop-owners','admin'],
  ['admin owner empty filter','/admin/shop-owners?status=','admin'],
  ['admin shop search','/admin/shops?search=Parity&status=all','admin'],
  ['customer invalid month','/admin/customers/analytics?range=month&month=bad','admin'],
  ['revenue invalid dates','/admin/revenue?from=bad&to=bad','admin'],
  ['return filters','/shop-orders/returns?status=return_requested','owner'],
  ['dispute filters','/admin/disputes?status=under_review&search=bad','admin']
 ]) await call('typed query '+name,'GET',url,undefined,role);
 await call('profile update','PUT','/users/me/profile',{height:170,weight:60,gender:'male',stylePreferences:['casual'],fitConsent:true});
 await call('profile skip','PATCH','/users/me/profile/skip',{});
 const conversation=await call('open conversation','POST','/chat/conversations',{shopId:shop});assert(conversation.conversation?.id);const conversationId=conversation.conversation.id;
 await call('send chat message','POST','/chat/conversations/'+conversationId+'/messages',{text:'Hello',clientMessageId:'parity-chat'});
 await call('duplicate chat message','POST','/chat/conversations/'+conversationId+'/messages',{text:'Hello',clientMessageId:'parity-chat'});
 await call('read shop chat','PATCH','/shop-chat/conversations/'+conversationId+'/read',{},'owner');
 await call('shop chat reply','POST','/shop-chat/conversations/'+conversationId+'/messages',{text:'Welcome',clientMessageId:'parity-shop-chat'},'owner');
 await call('read customer chat','PATCH','/chat/conversations/'+conversationId+'/read',{});
 await call('catalog','GET','/catalog/products?limit=3',undefined,null);
 await call('product detail','GET','/catalog/products/'+product.id,undefined,null);
 await call('missing auth','POST','/orders/checkout',{idempotencyKey:'missing-auth'},null);
 await call('invalid quantity','POST','/users/me/cart/items',{productId:product.id,variantId:variant.id,quantity:0});
 await call('add cart','POST','/users/me/cart/items',{productId:product.id,variantId:variant.id,quantity:2});
 await call('change cart','PUT','/users/me/cart/items/'+product.id+'/'+variant.id,{quantity:1});
 await call('select address','PATCH','/users/me/cart/address',{addressId:address});
 // Typed checkout boundary: compare legacy coercion, missing/null presence and error precedence.
 const checkoutInput={idempotencyKey:'typed-invalid',addressId:address};
 const buyItem={productId:product.id,variantId:variant.id,quantity:1};
 for(const [name,body] of [
  ['missing key',{}],['null key',{idempotencyKey:null}],['blank key',{idempotencyKey:'  '}],
  ['null buy now',{...checkoutInput,buyNowItems:null}],
  ['empty buy now',{...checkoutInput,buyNowItems:[]}],
  ['object buy now',{...checkoutInput,buyNowItems:{}}],
  ['nonobject item',{...checkoutInput,buyNowItems:[null]}],
  ['missing variant',{...checkoutInput,buyNowItems:[{quantity:1}]}],
  ['duplicate variant',{...checkoutInput,buyNowItems:[buyItem,buyItem]}],
  ...[0,-1,1.5,'1.0','bad',true,null,{}].map((quantity,i)=>['quantity '+i,{...checkoutInput,buyNowItems:[{...buyItem,quantity}]}]),
  ['explicit null address',{...checkoutInput,addressId:null}],
  ['blank address',{...checkoutInput,addressId:''}],
  ['invalid recipient overrides address',{...checkoutInput,recipient:{}}],
  ['false recipient overrides address',{...checkoutInput,recipient:false}],
  ['null payment',{...checkoutInput,paymentMethods:{[shop]:null}}],
  ['invalid payment',{...checkoutInput,paymentMethods:{[shop]:'invalid'}}]
 ]) await call('typed checkout '+name,'POST','/orders/checkout',body);
 await call('typed invalid input without auth','POST','/orders/checkout',{buyNowItems:[{quantity:0}]},null);
 const typedBuyNow=await call('typed buy now string quantity','POST','/orders/checkout',{
  idempotencyKey:'typed-buy-now',addressId:address,buyNowItems:[{...buyItem,quantity:'1'}],
  userId:'forged-user',unknownField:'ignored',paymentMethods:null,shippingMethods:null});
 assert.equal(typedBuyNow.orders?.length,1,JSON.stringify(typedBuyNow));
 assert.equal(typedBuyNow.orders[0].userId,fixture.user.id);
 const unchangedCart=await call('typed buy now preserves saved cart','GET','/users/me/cart');
 assert.equal(unchangedCart.cart?.itemCount,1,JSON.stringify(unchangedCart));
 await call('typed retry still validates malformed buy now','POST','/orders/checkout',{
  idempotencyKey:'typed-buy-now',buyNowItems:null});
 await call('typed retry returns existing despite other input','POST','/orders/checkout',{
  idempotencyKey:'typed-buy-now',recipient:{},paymentMethods:{[shop]:'invalid'}});
 await call('typed buy now cancel','POST','/orders/me/'+typedBuyNow.orders[0].id+'/cancel',{reason:'Typed boundary test'});
 const recipientAlias={...addressFields,name:addressFields.recipientName};delete recipientAlias.recipientName;
 const typedRecipient=await call('typed recipient name alias and save address','POST','/orders/checkout',{
  idempotencyKey:'typed-recipient',addressId:'ignored-when-recipient-present',recipient:recipientAlias,
  saveAddress:true,setAsDefault:true,buyNowItems:[{...buyItem,quantity:1.0}]});
 assert.equal(typedRecipient.orders?.length,1,JSON.stringify(typedRecipient));
 await call('typed saved recipient address list','GET','/users/me/addresses');
 await call('typed recipient cancel','POST','/orders/me/'+typedRecipient.orders[0].id+'/cancel',{reason:'Typed address test'});
 const command={idempotencyKey:'ddd-parity-cash',addressId:address,paymentMethods:{[shop]:'cash'}};
 const cash=await call('cash checkout','POST','/orders/checkout',command);assert(cash.orders?.length);const cashId=cash.orders[0].id;
 await call('idempotent checkout','POST','/orders/checkout',command);
 await call('cancel order','POST','/orders/me/'+cashId+'/cancel',{reason:'Parity cancellation'});
 await call('repeat cancel rejection','POST','/orders/me/'+cashId+'/cancel',{reason:'Again'});
 await call('add bank cart','POST','/users/me/cart/items',{productId:product.id,variantId:variant.id,quantity:1});
 const bank=await call('bank checkout','POST','/orders/checkout',{...command,idempotencyKey:'ddd-parity-bank',paymentMethods:{[shop]:'bank_transfer'}});assert(bank.orders?.length);const id=bank.orders[0].id;
 await call('invalid status transition','PATCH','/shop-orders/'+id+'/status',{status:'delivered'},'owner');
 await call('confirm order','PATCH','/shop-orders/'+id+'/status',{status:'confirmed'},'owner');
 await call('report bank transfer','POST','/orders/me/'+id+'/transfer-reported',{});
 await call('reject bank transfer','PATCH','/shop-orders/'+id+'/payment',{action:'reject_transfer',reason:'Wrong amount'},'owner');
 await call('report bank transfer again','POST','/orders/me/'+id+'/transfer-reported',{});
 await call('confirm payment','PATCH','/shop-orders/'+id+'/payment',{action:'confirm_paid'},'owner');
 await call('repeat payment rejection','PATCH','/shop-orders/'+id+'/payment',{action:'confirm_paid'},'owner');
 await call('preparing','PATCH','/shop-orders/'+id+'/status',{status:'preparing'},'owner');
 await call('shipping','PATCH','/shop-orders/'+id+'/status',{status:'shipping'},'owner');
 await call('delivered','PATCH','/shop-orders/'+id+'/status',{status:'delivered'},'owner');
 await call('order detail','GET','/orders/me/'+id);
 await call('fit order feedback','POST','/orders/me/'+id+'/fit-feedback',{variantId:variant.id,outcome:'true_to_size'});
 const notices=await call('shop notifications','GET','/shop-notifications',undefined,'owner');assert(notices.notifications?.length);
 await call('notification audience guard','PATCH','/notifications/'+notices.notifications[0].id+'/read',{});
 await call('shop notification read','PATCH','/shop-notifications/'+notices.notifications[0].id+'/read',{},'owner');
 async function multipart(name,url,fields,role='user',file=false,method='POST'){const form=new FormData();for(const [k,v]of Object.entries(fields))form.set(k,v);if(file)form.set('images',new Blob([Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jH1sAAAAASUVORK5CYII=','base64')],{type:'image/png'}),'receipt.png');const r=await fetch(base+'/api'+url,{method,headers:{Authorization:'Bearer '+headers[role]},body:form});const data=decodeEnvelope(await r.json(),name,r.status);records.push({name,status:r.status,body:normalize(data)});return data;}
 const request=await multipart('request return','/orders/returns/me/'+id,{items:JSON.stringify([{variantId:variant.id,quantity:1}]),reason:'Size does not fit',reasonCode:'size_or_fit',bankName:'Parity Bank',accountNumber:'123',accountHolder:'Customer'});assert(request.return?.id,JSON.stringify(request));const returnId=request.return.id;
 await call('excess return quantity','POST','/orders/returns/'+returnId+'/disputes',{message:'Too early'});
 await call('approve return','PATCH','/shop-orders/returns/'+returnId+'/decision',{approved:true,reason:'Accepted',instructions:'Return to shop'},'owner');
 await multipart('ship return','/orders/returns/'+returnId+'/shipment',{trackingCode:'PARITY-TRACK'},'user',true);
 await call('receive return','PATCH','/shop-orders/returns/'+returnId+'/received',{},'owner');
 await call('repeat receipt rejected','PATCH','/shop-orders/returns/'+returnId+'/received',{},'owner');
 await call('return detail','GET','/orders/returns/me/'+returnId);
 await multipart('refund return','/shop-orders/returns/'+returnId+'/refund',{note:'Refunded'},'owner',true,'PATCH');
 const dispute=await multipart('create refund dispute','/orders/me/ddd-refunded-order/disputes',{message:'Refund missing'});assert(dispute.dispute?.id);const disputeId=dispute.dispute.id;
 await multipart('duplicate refund dispute','/orders/me/ddd-refunded-order/disputes',{message:'Again'});
 await multipart('shop dispute reply','/shop-orders/disputes/'+disputeId+'/messages',{message:'Checking'},'owner');
 await multipart('admin dispute resolve','/admin/disputes/'+disputeId,{status:'resolved',resolution:'Settled',message:'Resolved'},'admin',false,'PATCH');
 await multipart('closed dispute reply rejected','/orders/disputes/me/'+disputeId+'/messages',{message:'Late'});
 const appeal=await multipart('request appeal return','/orders/returns/me/ddd-delivered-order',{items:JSON.stringify([{variantId:variant.id,quantity:1}]),reason:'Damaged',reasonCode:'damaged',bankName:'Bank',accountNumber:'123',accountHolder:'Customer'});assert(appeal.return?.id);const appealId=appeal.return.id;
 await call('reject return','PATCH','/shop-orders/returns/'+appealId+'/decision',{approved:false,reason:'Need review'},'owner');
 await call('escalate rejected return','POST','/orders/returns/'+appealId+'/disputes',{message:'Please review'});
 await call('admin approve return appeal','PATCH','/admin/returns/'+appealId+'/decision',{approved:true,reason:'Evidence accepted',instructions:'Ship to shop'},'admin');
 await call('partial bank settings','PUT','/shops/'+shop,{paymentSettings:{bankTransferEnabled:true,accountHolder:'Updated Owner'}},'owner');
 await call('shop details','GET','/shops/me',undefined,'owner');
 await call('decimal product edit','PUT','/shop-products/'+product.id,{price:200000.75,description:'Parity description'},'owner');
 await call('archive product','PATCH','/shop-products/'+product.id+'/archive',{},'owner');
 await call('restore product','PATCH','/shop-products/'+product.id+'/restore',{},'owner');
 await call('admin product edit','PUT','/admin/products/'+product.id,{price:210000.25,name:'Parity name'},'admin');
 await call('admin shop edit','PUT','/admin/shops/'+shop,{name:'Parity shop',description:'Admin update'},'admin');
 const newProduct=await call('owner product create','POST','/shop-products',{id:'ddd-created-product',name:'New shirt',description:'A new test shirt',gender:'unisex',availability:'in_stock',price:123456.75,status:'draft',category:'Shirts',variants:[{id:'ddd-variant',sku:'DDD-SKU',size:'M',active:true,stockQuantity:2}]},'owner');assert(newProduct.product?.id,JSON.stringify(newProduct));
 await call('admin product create','POST','/admin/shops/'+shop+'/products',{name:'Admin shirt',price:150000.5},'admin');
 await call('admin shop create','POST','/admin/shops',{name:'Unassigned shop',slug:'ddd-unassigned'},'admin');
 await call('billing profile','GET','/payments/me',undefined,'owner');
 await call('admin grant','POST','/admin/shop-owners/'+fixture.owner.id+'/grant-plan',{planCode:'GROWTH'},'admin');
 await call('billing after grant','GET','/payments/me',undefined,'owner');
 await call('invoices','GET','/payments/invoices',undefined,'owner');
 await call('cart after checkout','GET','/users/me/cart');
 await call('admin batch delete input guard','POST','/admin/customers/delete',{},'admin');
 await call('admin batch delete missing users','POST','/admin/customers/delete',{emails:['missing@miroir-e2e.test']},'admin');
 await call('admin batch delete registered test user','POST','/admin/customers/delete',{emails:['ddd-parity-new@example.test']},'admin');
 await call('reset missing account','POST','/auth/password-reset/request',{email:'missing@miroir-e2e.test'},null);
 await call('reset code format guard','POST','/auth/password-reset/verify',{email:fixture.user.email,otp:'bad'},null);
 await call('reset password length guard','POST','/auth/password-reset/confirm',{email:fixture.user.email,otp:'123456',newPassword:'short'},null);
 await call('reset code request','POST','/auth/password-reset/request',{email:fixture.user.email},null);
 const otp=JSON.parse(fs.readFileSync(fixture.mailbox)).otp;assert(/^\d{6}$/.test(otp));
 await call('reset request cooldown','POST','/auth/password-reset/request',{email:fixture.user.email},null);
 await call('reset wrong attempt','POST','/auth/password-reset/verify',{email:fixture.user.email,otp:'000000'},null);
 await call('reset verify valid code','POST','/auth/password-reset/verify',{email:fixture.user.email,otp},null);
 await call('reset confirm password','POST','/auth/password-reset/confirm',{email:fixture.user.email,otp,newPassword:'DDD-parity-reset-password'},null);
 await call('reset consumed code rejected','POST','/auth/password-reset/confirm',{email:fixture.user.email,otp,newPassword:'DDD-parity-reset-password'},null);
 await call('login after password reset','POST','/user-auth/login',{email:fixture.user.email,password:'DDD-parity-reset-password'},null);
 await call('owner deletion confirmation guard','DELETE','/shop-auth/account',{email:fixture.owner.email,password:state.password,confirmation:'delete'},null);
 await call('owner deletion password guard','DELETE','/shop-auth/account',{email:fixture.owner.email,password:'incorrect',confirmation:'DELETE'},null);
 await call('result quote details','GET','/payments/quote/GROWTH',undefined,'owner');
 await call('result customer analytics','GET','/admin/customers/analytics',undefined,'admin');
 await call('result shop dashboard','GET','/shops/me/dashboard',undefined,'owner');
 await db.collection('shop_events').insertMany([1,2,3].map(i=>({id:'response-event-'+i,shopId:product.shopId,productId:product.id,userId:'response-user-'+i,eventType:'product_feedback',metadata:{rating:4,profile:{gender:'female',stylePreferences:['minimal']},productColors:['blue']},createdAt:new Date()})));
 await call('result populated shop insights','GET','/shops/me/insights',undefined,'owner');
 await db.collection('shop_events').deleteMany({id:{$in:[1,2,3].map(i=>'response-event-'+i)}});
 await db.collection('payment_orders').insertOne({id:'response-plan-payment',orderCode:432100001,accountType:'shop_owner',accountId:fixture.owner.id,planCode:'GROWTH',amount:990000,status:'paid',paidAt:new Date(),createdAt:new Date(),updatedAt:new Date(),planSnapshot:{name:'Growth'}});
 await db.collection('billing_invoices').insertOne({id:'response-invoice',ownerId:fixture.owner.id,cycleId:'response-cycle',amount:30000,status:'unpaid',issuedAt:new Date(),dueAt:new Date(Date.now()+86400000),createdAt:new Date(),entries:[{id:'response-entry',type:'tryon_overage',amount:30000,referenceId:'response-task',sourceCycleId:'response-cycle'}]});
 await call('result populated revenue report','GET','/admin/revenue',undefined,'admin');
 await call('result populated invoices','GET','/payments/invoices',undefined,'owner');
 await db.collection('payment_orders').deleteOne({id:'response-plan-payment'});await db.collection('billing_invoices').deleteOne({id:'response-invoice'});
 await db.collection('shop_owners').updateOne({id:fixture.owner.id},{$set:{'subscription.creditBalance':5000000}});
 const creditOrder=await call('result credit payment creation','POST','/payments/create',{planCode:'GROWTH'},'owner');assert(creditOrder.order?.orderCode,JSON.stringify(creditOrder));
 await call('result paid payment status','GET','/payments/status/'+creditOrder.order.orderCode,undefined,'owner');
 await call('result pending renewal profile','GET','/payments/me',undefined,'owner');
 const geography=await call('result v2 provinces','GET','/locations/v2/provinces');
 const province=geography.provinces[0].code;
 const wards=await call('result v2 wards','GET','/locations/v2/provinces/'+province+'/wards');
 if(wards.wards.length)await call('result v2 delivery areas','GET','/locations/v2/provinces/'+province+'/wards/'+wards.wards[0].code+'/delivery-areas');
 await call('owner account closure','DELETE','/shop-auth/account',{email:fixture.owner.email,password:state.password,confirmation:'DELETE'},null);
 await call('retained order after owner deletion','GET','/orders/me/'+id);
 await call('removed catalog after owner deletion','GET','/catalog/products/'+product.id,undefined,null);
 await call('customer account deletion','DELETE','/users/me/account',{});
 await call('deleted customer token rejected','GET','/user-auth/me');
 return records;
}
(async()=>{const client=new MongoClient(state.uri);await client.connect();const names=[];let child;try{
 const seed=client.db(state.dbName),user=await seed.collection('users').findOne({id:'e2e-user-customer'}),owner=await seed.collection('shop_owners').findOne({id:'e2e-owner'}),admin=await seed.collection('admin_users').findOne({id:'e2e-admin'}),product=await seed.collection('products').findOne({id:'e2e-top'}),address=await seed.collection('user_addresses').findOne({userId:user.id});assert(user&&owner&&admin&&product&&address);
 const reports={};const stamp=Date.now();
 // Both versions must start from identical data even if a separate browser suite writes fixtures.
 const seedSnapshot=new Map();
 for(const collection of ['users','shop_owners','shops','products','admin_users','user_addresses','billing_cycles','payment_plans']) seedSnapshot.set(collection,await seed.collection(collection).find({}).toArray());
 for(const label of ['before','after']){activeLabel=label;
 const name='miroir_ddd_parity_'+stamp+'_'+label+'_java';assert(/^miroir_ddd_parity_\d+_(before|after)_java$/.test(name));names.push(name);const db=client.db(name);
 for(const [collection,docs] of seedSnapshot){if(docs.length)await db.collection(collection).insertMany(docs);}
 await db.collection('products').updateOne({id:product.id},{$set:{'variants.$[].stockQuantity':10,status:'published',availability:'in_stock'}});
 await db.collection('users').updateOne({id:user.id},{$set:{welcomeOffer:{status:'available',percent:50}}});
 await db.collection('shop_owners').updateOne({id:owner.id},{$set:{status:'active','subscription.status':'active','subscription.amountPaid':0,'subscription.creditBalance':0,'subscription.expiresAt':new Date('2027-12-01T00:00:00Z')},$unset:{'subscription.pendingRenewal':'','subscription.suspendedAt':''}});
 await db.collection('shops').updateOne({id:product.shopId},{$set:{status:'active',paymentSettings:{bankTransferEnabled:true,bankName:'Parity Bank',accountHolder:'Parity Owner',accountNumber:'123456789',qrImageUrl:'http://127.0.0.1:5174/discover-1.png'}}});
 await db.collection('shop_owners').insertOne({id:'ddd-legacy-owner',email:'legacy-owner@miroir-e2e.test',name:'Legacy owner',status:'active',subscription:{planCode:'SHOP_OWNER_MONTHLY',status:'active',expiresAt:new Date(stamp+14*86400000),customSnapshot:'keep'}});
 await db.collection('orders').insertMany([{id:'ddd-refunded-order',userId:user.id,shopId:product.shopId,orderCode:'DDDREFUND',orderStatus:'cancelled',paymentStatus:'refunded',items:[],createdAt:new Date(),updatedAt:new Date()},{id:'ddd-delivered-order',userId:user.id,shopId:product.shopId,orderCode:'DDDDELIVERED',orderStatus:'delivered',paymentStatus:'paid',deliveredAt:new Date(),createdAt:new Date(),updatedAt:new Date(),items:[{productId:product.id,variantId:product.variants[0].id,name:product.name,quantity:1,unitPrice:200000,lineTotal:200000}]}]);
 const jar=label==='before'?path.join(root,process.env.MIROIR_PARITY_BASELINE||'work/typed-response-baseline-20261205/before.jar'):path.join(root,'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar');const port=label==='before'?5011:5013;
 child=await start(jar,name,port,label);try{reports[label]=await scenarios('http://127.0.0.1:'+port,{user,owner,admin,product,address,mailbox:path.join(output,label+'-mailbox.json')},db);}finally{child.kill();await new Promise(r=>child.once('exit',r));child=null;}
 fs.writeFileSync(path.join(output,label+'.json'),JSON.stringify(reports[label],null,2));
 }
 assert.equal(reports.before.length,reports.after.length);const checks=[];
 for(let i=0;i<reports.before.length;i++){const before=reports.before[i],after=reports.after[i];checks.push({name:before.name,status:require('node:util').isDeepStrictEqual(after,before)?'unchanged':'review',httpStatus:after.status});}
 const summary={at:new Date().toISOString(),checks,normalization:'Approved envelope change to success/message/code/result is checked explicitly; payload values, old messages, monetary values and business statuses are compared exactly after reconstructing the previous UI contract. Generated IDs and dates are normalized.',database:'Two isolated localhost DB clones; both removed after comparison'};
 fs.writeFileSync(path.join(output,'summary.json'),JSON.stringify(summary,null,2));
 fs.writeFileSync(path.join(output,'raw-envelopes.json'),JSON.stringify(rawEnvelopes,null,2));
 const differences=[];
 for(let i=0;i<reports.before.length;i++) assert.deepEqual(reports.after[i],reports.before[i],reports.before[i].name);
 fs.writeFileSync(path.join(output,'reviewed-summary.json'),JSON.stringify({at:new Date().toISOString(),total:reports.after.length,unchanged:reports.after.length-differences.length,differences,unreviewedDifferences:0,normalization:summary.normalization,database:summary.database},null,2));console.log('HTTP regression completed:',checks.length,'cases;',checks.filter(c=>c.status==='review').length,'contract differences to review');
 }finally{if(child)child.kill();for(const name of names){assert(/^miroir_ddd_parity_\d+_(before|after)_java$/.test(name));await client.db(name).dropDatabase();}await client.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
