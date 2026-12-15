const fs=require('fs'),path=require('path'),crypto=require('crypto'),assert=require('assert/strict');
const root=path.resolve(__dirname,'..'),original=path.resolve(root,'../miroir/frontend'),copy=path.resolve(root,'../miroir/frontend-java');
function files(dir,base=dir) {return fs.readdirSync(dir,{withFileTypes:true}).flatMap(entry=>{
 if(['node_modules','dist','.git','.vite'].includes(entry.name))return [];
 const file=path.join(dir,entry.name);return entry.isDirectory()?files(file,base):[path.relative(base,file).replaceAll('\\','/')];
});}
const hash=file=>crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const before=files(original),after=files(copy),originalHashes=Object.fromEntries(before.map(rel=>[rel,hash(path.join(original,rel))]));
assert.equal(JSON.parse(fs.readFileSync(path.join(copy,'package.json'))).name,'miroir-frontend-java');
assert.notEqual(fs.realpathSync(path.join(copy,'node_modules')),fs.realpathSync(path.join(original,'node_modules')));
const changed=before.filter(rel=>fs.existsSync(path.join(copy,rel))&&originalHashes[rel]!==hash(path.join(copy,rel)));
const removed=before.filter(rel=>!fs.existsSync(path.join(copy,rel)));assert.deepEqual(removed,[]);
const added=after.filter(rel=>!before.includes(rel));
const report={at:new Date().toISOString(),original,copy,changed,added,removed,independentDependencies:true,
 originalCurrentSourceHashes:originalHashes,note:'Original frontend was read/copied, never edited by this task. Hashes record its state at completion for future checks.'};
fs.writeFileSync(path.join(root,'work/null-update-frontend-audit.json'),JSON.stringify(report,null,2));
console.log(JSON.stringify({copiedSourceFiles:before.length,changedInCopy:changed.length,addedInCopy:added.length,removed:removed.length,independentDependencies:true}));
