// One-time, baseline-guarded source migration. No database/provider access.
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..');
const baseline=path.join(root,'work/direct-command-baseline-20261205');
const controller=path.join(root,'miroir-controller/src/main/java');
function files(p){return fs.readdirSync(p,{withFileTypes:true}).flatMap(e=>e.isDirectory()?files(path.join(p,e.name)):[path.join(p,e.name)]);}
const methods=[],mapping=[];
for(const file of files(controller).filter(p=>p.endsWith('RequestMapper.java'))){
 const source=fs.readFileSync(file,'utf8');
 const imports=Object.fromEntries([...source.matchAll(/import ([\w.]+);/g)].map(m=>[m[1].split('.').pop(),m[1]]));
 for(const m of source.matchAll(/public static ([\w.]+) (toCommand|toQuery)\((\w+Request) request[^)]*\)\s*\{/g)){
  let depth=1,end=m.index+m[0].length;
  for(;end<source.length&&depth;end++){if(source[end]==='{')depth++;if(source[end]==='}')depth--;}
  const keep=m[3].startsWith('Checkout')||m[3]==='PaymentWebhookRequest';
  const item={dto:m[3],input:m[1],dtoFqn:imports[m[3]],inputFqn:imports[m[1]],mapper:path.basename(file,'.java'),method:m[2],file,start:m.index,end,keep};
  methods.push(item);if(!keep){assert.ok(item.dtoFqn);assert.ok(item.inputFqn);mapping.push(item);}
 }
}
assert.equal(mapping.length,50);
fs.writeFileSync(path.join(root,'work/direct-command-mapping.json'),JSON.stringify(mapping.map(({dto,input,dtoFqn,inputFqn,mapper,method})=>({dto,input,dtoFqn,inputFqn,mapper,method})),null,2));
if(!process.argv.includes('--apply')){console.log(JSON.stringify(mapping.map(x=>({from:x.dto,to:x.input})),null,2));process.exit(0);}
assert.ok(fs.existsSync(path.join(baseline,'before.jar')));
function replaceTypes(source){
 for(const item of mapping)source=source.replaceAll(item.dtoFqn,item.inputFqn);
 for(const item of mapping)source=source.replace(new RegExp('\\b'+item.dto+'\\b','g'),item.input);
 return source;
}
function unwrap(source,mapper){
 const re=new RegExp('\\b'+mapper+'\\.to(?:Command|Query)\\(','g');
 let match;
 while((match=re.exec(source))){
  let end=match.index+match[0].length,depth=1;
  for(;end<source.length&&depth;end++){if(source[end]==='(')depth++;if(source[end]===')')depth--;}
  const inside=source.slice(match.index+match[0].length,end-1);
  source=source.slice(0,match.index)+inside+source.slice(end);re.lastIndex=match.index;
 }
 return source;
}
for(const file of files(controller).filter(p=>p.endsWith('.java')&&!p.includes(path.sep+'mapper'+path.sep)&&!p.includes(path.sep+'dto'+path.sep))){
 let source=replaceTypes(fs.readFileSync(file,'utf8'));
 for(const name of new Set(mapping.map(x=>x.mapper))){
  if(name==='CommerceRequestMapper'||name==='BillingRequestMapper')continue;
  source=unwrap(source,name).replace(new RegExp('import [\\w.]+\\.'+name+';\\s*','g'),'');
 }
 // Commerce's only remaining mapper call is authenticated checkout; billing's is webhook.
 for(const name of ['CommerceRequestMapper','BillingRequestMapper']){
  const re=new RegExp('\\b'+name+'\\.to(?:Command|Query)\\(','g');let m;
  while((m=re.exec(source))){let end=m.index+m[0].length,depth=1,commas=0;
   for(;end<source.length&&depth;end++){const c=source[end];if(c==='(')depth++;if(c===')')depth--;if(c===','&&depth===1)commas++;}
   const inside=source.slice(m.index+m[0].length,end-1);
   const keep=name==='CommerceRequestMapper'?commas>0:/PaymentWebhookRequest/.test(source)&&/webhook/i.test(source.slice(Math.max(0,m.index-180),m.index));
   if(keep){re.lastIndex=end;continue;}
   // Webhook is the only billing mapper call in its controller, so preserve by file.
   if(name==='BillingRequestMapper'&&source.includes('@RequestBody PaymentWebhookRequest')){re.lastIndex=end;continue;}
   source=source.slice(0,m.index)+inside+source.slice(end);re.lastIndex=m.index;
  }
  if(!new RegExp('\\b'+name+'\\.').test(source))source=source.replace(new RegExp('import [\\w.]+\\.'+name+';\\s*','g'),'');
 }
 // Parsed multipart items already have the application type; preserve its null-item error contract.
 source=source.replace(/RequestBinding\.array\(b\.items\(\), ReturnLineInput\.class\)\.stream\(\)\s*\.map\(ReturnsRequestMapper::toCommand\)\s*\.toList\(\)/g,'RequestBinding.array(b.items(), ReturnLineInput.class)');
 source=source.replace(/\.map\(ReturnsRequestMapper::toCommand\)/g,'.map(item -> { if (item == null) throw new ApiFailure(400, "Return items must not be null."); return item; })');
 fs.writeFileSync(file,source);
}
for(const file of new Set(methods.map(x=>x.file))){
 const keep=methods.filter(x=>x.file===file&&x.keep);
 if(!keep.length){fs.unlinkSync(file);continue;}
 let source=fs.readFileSync(file,'utf8');
 for(const item of methods.filter(x=>x.file===file&&!x.keep).sort((a,b)=>b.start-a.start))source=source.slice(0,item.start)+source.slice(item.end);
 source=source.replace(/^import ([\w.]+);\r?\n/gm,(line,fqn)=>{
  const name=fqn.split('.').pop();return new RegExp('\\b'+name+'\\b').test(source.slice(source.indexOf('/**')))?line:'';
 });
 fs.writeFileSync(file,source);
}
for(const item of mapping){
 const file=path.join(controller,item.dtoFqn.replaceAll('.',path.sep)+'.java');
 assert.ok(fs.existsSync(file));fs.unlinkSync(file);
}
console.log('Removed 50 duplicate DTOs and 8 mapper classes; retained checkout and webhook mappings.');
