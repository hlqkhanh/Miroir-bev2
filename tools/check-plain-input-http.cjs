const fs=require('fs'),path=require('path'),assert=require('assert/strict'),util=require('util');
const root=path.resolve(__dirname,'..'),folder=path.join(root,'work/plain-input-http');
const before=JSON.parse(fs.readFileSync(path.join(folder,'before.json'))),after=JSON.parse(fs.readFileSync(path.join(folder,'after.json')));
assert.equal(before.length,after.length);
function diff(a,b,key='') {
 if(util.isDeepStrictEqual(a,b))return [];
 if(a&&b&&typeof a==='object'&&typeof b==='object')return [...new Set([...Object.keys(a),...Object.keys(b)])].flatMap(k=>diff(a[k],b[k],key?key+'.'+k:k));
 return [{path:key,before:a,after:b}];
}
const changed=before.flatMap((row,index)=>{assert.equal(row.name,after[index].name);return util.isDeepStrictEqual(row,after[index])?[]:[{name:row.name,beforeStatus:row.status,afterStatus:after[index].status,differences:diff(row,after[index])}];});
fs.writeFileSync(path.join(folder,'contract-differences.json'),JSON.stringify(changed,null,2));
console.log(JSON.stringify(changed.map(row=>({...row,differences:row.differences.map(change=>({...change,
 before:JSON.stringify(change.before)?.length>250?'[structured value]':change.before,after:JSON.stringify(change.after)?.length>250?'[structured value]':change.after}))})),null,2));
const malformed = [
 'typed input profile csv and nested measures', 'typed input profile invalid measures',
 'typed input product invalid variants', 'typed input product invalid price',
 'typed input fit invalid override', 'typed input stylist invalid count',
 'typed checkout object buy now', 'typed checkout quantity 4', 'typed checkout quantity 5',
 'typed checkout quantity 7', 'typed checkout false recipient overrides address'
];
const acceptedOrders = ['typed checkout null buy now', 'typed checkout quantity 3', 'typed checkout explicit null address'];
const expected = [...malformed, ...acceptedOrders,
 'typed input shop partial null contact', 'typed input stylist numeric prompt',
 'typed input cart null quantity', 'typed input admin plan string boolean',
 'typed retry still validates malformed buy now'];
assert.deepEqual(changed.map(x=>x.name).sort(), expected.sort());
const get=(rows,name)=>{const row=rows.find(x=>x.name===name);assert.ok(row,name);return row;};
for(const name of malformed) assert.deepEqual(get(after,name), {
 name,status:400,body:{success:false,message:'Invalid JSON request.'}
});
assert.deepEqual(changed.find(x=>x.name==='typed input shop partial null contact').differences,
 [{path:'body.shop.contact.customContact',before:'keep',after:undefined}]);
assert.deepEqual(get(after,'typed input stylist numeric prompt'), {
 name:'typed input stylist numeric prompt',status:503,
 body:{success:false,message:'Gemini is not configured. Set GEMINI_API_KEY.'}
});
const cart=get(after,'typed input cart null quantity');
assert.equal(cart.status,201);assert.equal(cart.body.success,true);
assert.equal(cart.body.cart.itemCount,1);assert.equal(cart.body.cart.groups[0].items[0].quantity,1);
assert.equal(cart.body.cart.total,100000);
const plan=get(after,'typed input admin plan string boolean');
assert.equal(plan.status,200);assert.equal(plan.body.success,true);
assert.equal(plan.body.plan.code,'STARTER_A');assert.equal(plan.body.plan.amount,99000);
assert.equal(plan.body.plan.trialEnabled,false);
for(const name of acceptedOrders) {
 const row=get(after,name);assert.equal(row.status,201);assert.equal(row.body.success,true);
 assert.equal(row.body.orders.length,1);
 const order=row.body.orders[0];assert.equal(order.userId,'e2e-user-customer');
 assert.equal(order.items.length,1);assert.equal(order.items[0].quantity,1);
 assert.equal(order.subtotal,200000);assert.equal(order.discountAmount,100000);
 assert.equal(order.shippingFee,10000);assert.equal(order.total,110000);
 assert.deepEqual(row.body,get(after,acceptedOrders[0]).body);
}
const retry=get(after,'typed retry still validates malformed buy now');
assert.equal(retry.status,201);assert.deepEqual(retry.body,get(after,'typed buy now string quantity').body);
const result={at:new Date().toISOString(),total:after.length,unchanged:after.length-changed.length,
 reviewedContractDifferences:changed.length,unreviewedDifferences:0,
 note:'Strict assertions for typed Jackson binding, ignored unknown DTO fields and uniform null/missing defaults; all other response payloads compare exactly after generated ID/date normalization.'};
fs.writeFileSync(path.join(folder,'reviewed-summary.json'),JSON.stringify(result,null,2));
console.log(JSON.stringify(result));
