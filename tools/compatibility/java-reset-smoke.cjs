process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
const fs=require('fs'),assert=require('assert/strict'),crypto=require('crypto'),path=require('path');
const {MongoClient}=require('module').createRequire(path.resolve('backend/package.json'))('mongodb');
const state=JSON.parse(fs.readFileSync('../miroir-java/work/test-state.json'));
assert(state.uri.startsWith('mongodb://127.0.0.1:27029/')&&state.dbName.endsWith('_java'));
const results=[];let client;
async function call(route,body,status=200,token){let r=await fetch('http://127.0.0.1:5001/api'+route,{method:'POST',headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:JSON.stringify(body)});let data=await r.json();assert.equal(r.status,status,JSON.stringify(data));return data;}
async function step(name,work){await work();results.push({name,status:'passed'});fs.writeFileSync('../miroir-java/work/reset-smoke.json',JSON.stringify(results,null,2));console.log('PASS',name);}
(async()=>{client=new MongoClient(state.uri);await client.connect();const db=client.db(state.dbName),email='java-reset-'+Date.now()+'@test.invalid';let otp;
await call('/user-auth/register',{email,name:'Reset Fixture',password:'Original-2026!'},201);
await step('reset sends only to local test mailbox and stores SHA256',async()=>{await call('/auth/password-reset/request',{email});let mail=JSON.parse(fs.readFileSync('../miroir-java/work/mailbox.json'));assert.deepEqual(mail.to,[email]);otp=mail.otp;assert.match(otp,/^\d{6}$/);let row=await db.collection('password_reset_otps').findOne({email});assert.equal(row.otpHash,crypto.createHash('sha256').update(otp).digest('hex'));assert(!JSON.stringify(row).includes('"otp":'));});
await step('cooldown prevents issuing another reset',async()=>{await call('/auth/password-reset/request',{email});assert.equal(await db.collection('password_reset_otps').countDocuments({email}),1);});
await step('invalid code fails then valid code verifies',async()=>{await call('/auth/password-reset/verify',{email,otp:otp==='000000'?'111111':'000000'},400);await call('/auth/password-reset/verify',{email,otp});});
await step('reset changes bcrypt login and consumes OTP',async()=>{await call('/auth/password-reset/confirm',{email,otp,newPassword:'New-Password-2026!'});await call('/user-auth/login',{email,password:'Original-2026!'},401);await call('/user-auth/login',{email,password:'New-Password-2026!'});await call('/auth/password-reset/confirm',{email,otp,newPassword:'New-Password-2026!'},400);});
await step('unknown email uses same non-disclosing response',async()=>{let result=await call('/auth/password-reset/request',{email:'absent-'+email});assert.equal(result.success,true);assert.equal(result.cooldownSeconds,60);});
console.log('SUMMARY',results.length,'reset checks passed');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(async()=>{await client?.close();});
