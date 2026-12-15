// Compare both completed regression reports. Only explicitly reviewed contract changes are allowed.
const fs=require('fs'),assert=require('assert/strict'),util=require('util'),path=require('path');
const root=path.resolve(__dirname,'..'),folder=path.join(root,'work/null-update-parity');
const before=JSON.parse(fs.readFileSync(path.join(folder,'before.json'))),after=JSON.parse(fs.readFileSync(path.join(folder,'after.json')));
assert.equal(before.length,after.length);
function differences(a,b,key='') {
 if(util.isDeepStrictEqual(a,b))return [];
 if(a&&b&&typeof a==='object'&&typeof b==='object')return [...new Set([...Object.keys(a),...Object.keys(b)])].flatMap(k=>differences(a[k],b[k],key?key+'.'+k:k));
 return [{path:key,before:a,after:b}];
}
const changed=before.flatMap((row,i)=>{assert.equal(row.name,after[i].name);return util.isDeepStrictEqual(row,after[i])?[]:[{name:row.name,differences:differences(row,after[i])}];});
fs.writeFileSync(path.join(folder,'contract-differences.json'),JSON.stringify(changed,null,2));
const shopCases=new Set(['typed input shop partial null contact','typed query catalog repeated params','typed query catalog price strings','catalog','product detail','partial bank settings','shop details','admin shop edit']);
for(const row of changed) {
 if(shopCases.has(row.name)) {
  for(const change of row.differences) {
   assert.match(change.path,/^body\.(?:shop|shops\.0|products\.\d+\.shop|product\.shop)\.(?:contact\.(?:address|email)|description)$/);
   assert(change.before===undefined||change.before==='');
   const expected=change.path.endsWith('.address')?'E2E address':change.path.endsWith('.email')?'owner@miroir-e2e.test':'Isolated local E2E fixture';
   assert.equal(change.after,expected,row.name+' '+change.path);
  }
 } else if(row.name==='typed input profile explicit null and false') {
  assert.deepEqual(row.differences,[{path:'body.user.profile.stylePreferences',before:[],after:undefined}]);
 } else if(row.name==='typed input shop invalid status') {
  const old=before.find(r=>r.name===row.name),actual=after.find(r=>r.name===row.name);
  assert.equal(old.status,400);assert.equal(old.body.message,'Shop status must be active or inactive.');
  const previous=after.find(r=>r.name==='typed input shop partial null contact');
  assert.deepEqual(actual,{name:row.name,status:200,body:previous.body});
 } else if(row.name==='typed input address partial explicit null') {
  assert.deepEqual(row.differences,[{path:'body.address.isDefault',before:false,after:true},{path:'body.address.label',before:'Khác',after:'Nhà riêng'}]);
 } else if(row.name==='typed saved recipient address list') {
  assert.deepEqual(row.differences,[{path:'body.addresses.1.label',before:'Khác',after:'Nhà riêng'}]);
 } else assert.fail('Unreviewed regression: '+row.name+' '+JSON.stringify(row.differences));
}
assert.equal(before.length,205);assert.equal(changed.length,12);
const summary={at:new Date().toISOString(),cases:before.length,unchanged:before.length-changed.length,intentionalContractChanges:changed.length,changes:changed,
 note:'All differing paths and values are asserted explicitly. Null skips updates; nested contact fields merge; downstream reads retain those preserved values.'};
fs.writeFileSync(path.join(folder,'summary.json'),JSON.stringify(summary,null,2));
console.log(JSON.stringify({cases:summary.cases,unchanged:summary.unchanged,intentionalContractChanges:summary.intentionalContractChanges,passed:true}));
