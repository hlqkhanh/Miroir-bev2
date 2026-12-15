process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const fs=require('fs'),assert=require('assert/strict'),path=require('path');const requireBackend=require('module').createRequire(path.resolve('backend/package.json')),jwt=requireBackend('jsonwebtoken');const secret='miroir-isolated-e2e-secret-not-for-production',admin=jwt.sign({adminId:'e2e-admin',role:'admin'},secret,{expiresIn:'2h'});const bindings=new Map(),reverse=new Map(),results=[],run=Date.now();let userToken,ownerToken,userId,ownerId,shopId,productId='parity-p-'+run,variantId='parity-v-'+run,addressId,first,second,returnId;
const uuid=/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i,oid=/^[0-9a-f]{24}$/i;function bind(a,b){if(a===b)return;if(bindings.has(a)){assert.equal(bindings.get(a),b,'inconsistent generated ID mapping');return;}assert(!reverse.has(b)||reverse.get(b)===a,'generated IDs collided');bindings.set(a,b);reverse.set(b,a);}
function prebind(a,b,key=''){if(!a||!b)return;if(typeof a==='object'&&typeof b==='object'){if(Array.isArray(a)&&Array.isArray(b)){for(let i=0;i<Math.min(a.length,b.length);i++)prebind(a[i],b[i],key);}else for(let k of Object.keys(a))if(k in b)prebind(a[k],b[k],k);return;}if(typeof a==='string'&&typeof b==='string'){if(key==='token'){let ac=jwt.verify(a,secret),bc=jwt.verify(b,secret);for(let k of Object.keys(ac)){if(k==='iat'||k==='exp')assert(Math.abs(ac[k]-bc[k])<=5);else assert.deepStrictEqual(bindings.get(ac[k])??ac[k],bc[k]);}bind(a,b);}else if(key==='actorKey'){const hash=x=>require('crypto').createHash('sha256').update(x).digest('hex');assert.equal(a,hash(userId));assert.equal(b,hash(bindings.get(userId)));bind(a,b);}else if((uuid.test(a)&&uuid.test(b))||(key==='_id'&&oid.test(a)&&oid.test(b))||/^MIR[0-9A-Z]+$/.test(a)||/publicId$/i.test(key))bind(a,b);}else if(key==='orderCode'&&typeof a==='number'&&typeof b==='number'&&a<0&&b<0)bind(a,b);}
function equal(a,b,p=''){if(typeof a==='string'&&typeof b==='string'&&/^\d{4}-\d\d-\d\dT.*Z$/.test(a)&&/^\d{4}-\d\d-\d\dT.*Z$/.test(b)){assert(Math.abs(Date.parse(a)-Date.parse(b))<=5000,p+' timestamp drift');return;}if(Array.isArray(a)&&Array.isArray(b)){assert.equal(a.length,b.length,p+' length');a.forEach((v,i)=>equal(v,b[i],p+'['+i+']'));return;}if(a&&b&&typeof a==='object'&&typeof b==='object'){assert.deepStrictEqual(Object.keys(a).sort(),Object.keys(b).sort(),p+' keys');for(let k of Object.keys(a))equal(a[k],b[k],p+'.'+k);return;}assert.deepStrictEqual(bindings.get(a)??a,b,p);}
function translate(v){if(bindings.has(v))return bindings.get(v);if(v instanceof FormData){let f=new FormData();for(let[k,value]of v)f.append(k,value instanceof Blob?value:translate(value));return f;}if(Array.isArray(v))return v.map(translate);if(v&&typeof v==='object')return Object.fromEntries(Object.entries(v).map(([k,value])=>[bindings.get(k)||k,translate(value)]));if(typeof v==='string'&&/^[\[{]/.test(v))try{return JSON.stringify(translate(JSON.parse(v)));}catch{}return v;}
function javaPath(url){for(const[a,b]of bindings)if(typeof a==='string'&&typeof b==='string')url=url.replaceAll(encodeURIComponent(a),encodeURIComponent(b));return url;}
async function pair(name,method,url,body,token=userToken,expected=200){let values=[];try{for(const port of[5000,5001]){let data=port===5001?translate(body):body,auth=port===5001?translate(token):token,form=data instanceof FormData;let r=await fetch('http://127.0.0.1:'+port+'/api'+(port===5001?javaPath(url):url),{method,headers:{...(auth?{Authorization:'Bearer '+auth}:{}),...(!form&&data?{'Content-Type':'application/json'}:{})},...(data?{body:form?data:JSON.stringify(data)}:{})});values.push({status:r.status,body:await r.json()});}prebind(values[0],values[1]);equal(values[0],values[1]);assert.equal(values[0].status,expected);results.push({name,status:'passed'});console.log('PASS',name);return values[0].body;}catch(e){results.push({name,status:'failed',error:e.message,node:values[0],java:values[1]});throw e;}finally{fs.writeFileSync('../miroir-java/work/write-parity.json',JSON.stringify({results,generatedIdMappings:bindings.size},null,2));}}
const form=(b,image=false)=>{let f=new FormData();for(let[k,v]of Object.entries(b))f.append(k,typeof v==='object'?JSON.stringify(v):String(v));if(image)f.append('images',new Blob([fs.readFileSync('frontend/public/discover-1.png')],{type:'image/png'}),'proof.png');return f;};
(async()=>{
let u=await pair('user register','POST','/user-auth/register',{email:'parity-u-'+run+'@test.invalid',name:'Parity Customer',password:'Parity-Test-2026!'},null,201);userToken=u.token;userId=u.user.id;
await pair('duplicate registration','POST','/user-auth/register',{email:'parity-u-'+run+'@test.invalid',name:'Parity Customer',password:'Parity-Test-2026!'},null,409);
await pair('profile update','PUT','/users/me/profile',{gender:'female',height:165,weight:55,bust:90,waist:74,hips:94,shoulder:38,fitConsent:true});
await pair('profile skip preserves completed flag','PATCH','/users/me/profile/skip',{});
let o=await pair('owner registration','POST','/shop-auth/register',{email:'parity-o-'+run+'@test.invalid',name:'Parity Owner',password:'Parity-Test-2026!'},null,201);ownerId=o.owner.id;
await pair('pending owner login','POST','/shop-auth/login',{email:'parity-o-'+run+'@test.invalid',password:'Parity-Test-2026!'},null,403);
await pair('admin owner approval','PATCH','/admin/shop-owners/'+ownerId+'/approve',{},admin);
ownerToken=(await pair('owner login','POST','/shop-auth/login',{email:'parity-o-'+run+'@test.invalid',password:'Parity-Test-2026!'},null)).token;
await pair('admin plan grant','POST','/admin/shop-owners/'+ownerId+'/grant-plan',{planCode:'STARTER_A'},admin,201);
let shop=await pair('shop create with default status','POST','/shops',{name:'Parity Shop '+run,slug:'parity-'+run},ownerToken,201);shopId=shop.shop.id;
await pair('shop bank settings','PUT','/shops/'+shopId,{paymentSettings:{bankTransferEnabled:true,bankName:'Test Bank',accountHolder:'Parity Owner',accountNumber:'00000000',qrImageUrl:'http://127.0.0.1:5173/discover-1.png'}},ownerToken);
await pair('required product validation','POST','/shop-products',{name:'Incomplete',price:100000},ownerToken,400);
let payload={id:productId,name:'Parity Shirt',category:'Top',description:'Parity fixture shirt',gender:'female',availability:'in_stock',status:'published',price:200000,imageUrl:'http://127.0.0.1:5173/discover-1.png',fitCategory:'top',variants:[{id:variantId,sku:'PARITY-'+run,size:'M',color:'White',stockQuantity:5,costPrice:50000,fitMeasurements:{chest:104,waist:90,hips:104,shoulder:40}}]};
await pair('owner creates published variant product','POST','/shop-products',payload,ownerToken,201);
await pair('favorite product toggle','POST','/users/me/favorites/'+productId+'/toggle',{});
await pair('favorite product list','GET','/users/me/favorites');
addressId=(await pair('address create','POST','/users/me/addresses',{addressVersion:'v2',provinceCode:'1',wardCode:'4',carrierLegacyWardCode:'4',recipientName:'Parity Customer',phone:'0901234567',addressLine:'123 Parity Street',label:'Home',isDefault:true},userToken,201)).address.id;
await pair('address partial update','PUT','/users/me/addresses/'+addressId,{label:'Work'});
await pair('select cart address','PATCH','/users/me/cart/address',{addressId});
await pair('selected address cannot be deleted','DELETE','/users/me/addresses/'+addressId,null,userToken,409);
await pair('add cart item','POST','/users/me/cart/items',{productId,variantId,quantity:1},userToken,201);
await pair('update cart quantity','PUT','/users/me/cart/items/'+productId+'/'+variantId,{quantity:2});
await pair('buy now preview','POST','/orders/buy-now/preview',{items:[{productId,variantId,quantity:1}]});
let checkout={idempotencyKey:'parity-first-'+run,addressId,addressVersion:'v2'};
first=(await pair('checkout transaction','POST','/orders/checkout',checkout,userToken,201)).orders[0];
await pair('idempotent checkout replay','POST','/orders/checkout',checkout,userToken,201);
await pair('customer cancellation','POST','/orders/me/'+first.id+'/cancel',{reason:'Parity cancellation'});
second=(await pair('bank transfer buy now checkout','POST','/orders/checkout',{idempotencyKey:'parity-bank-'+run,addressId,addressVersion:'v2',buyNowItems:[{productId,variantId,quantity:2}],paymentMethods:{[shopId]:'bank_transfer'}},userToken,201)).orders[0];
await pair('report transfer','POST','/orders/me/'+second.id+'/transfer-reported',new FormData());
await pair('reject transfer','PATCH','/shop-orders/'+second.id+'/payment',{action:'reject_transfer',reason:'Please recheck'},ownerToken);
await pair('report transfer again','POST','/orders/me/'+second.id+'/transfer-reported',new FormData());
await pair('confirm transfer','PATCH','/shop-orders/'+second.id+'/payment',{action:'confirm_paid'},ownerToken);
for(const status of['confirmed','preparing','shipping','delivered'])await pair('owner status '+status,'PATCH','/shop-orders/'+second.id+'/status',{status},ownerToken);
returnId=(await pair('partial return request','POST','/orders/returns/me/'+second.id,form({items:[{variantId,quantity:1}],reason:'Size issue',reasonCode:'size_or_fit',bankName:'Test Bank',accountNumber:'000000',accountHolder:'Parity Customer'}),userToken,201)).return.id;
await pair('approve return','PATCH','/shop-orders/returns/'+returnId+'/decision',{approved:true,reason:'Accepted',instructions:'123 Return Street'},ownerToken);
await pair('return shipment proof','POST','/orders/returns/'+returnId+'/shipment',form({trackingCode:'PARITY-RETURN'},true));
await pair('receive and restock return','PATCH','/shop-orders/returns/'+returnId+'/received',{},ownerToken);
await pair('refund proof and commission adjustment','PATCH','/shop-orders/returns/'+returnId+'/refund',form({note:'Parity refund'},true),ownerToken);
await pair('fit feedback','POST','/orders/me/'+second.id+'/fit-feedback',{variantId,outcome:'true_to_size'},userToken,201);
await pair('fit recommendation with default preference','POST','/fit/recommendations',{productId});
await pair('product review default context','POST','/catalog/products/'+productId+'/feedback',{rating:5,comment:'Parity review'} ,userToken,201);
console.log('SUMMARY',results.length,'paired write flows passed');
})().catch(e=>{console.error('FAIL',results.at(-1)?.name,e.message);process.exitCode=1});
