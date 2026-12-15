process.chdir(process.env.MIROIR_NODE_SOURCE || require('path').resolve(__dirname, '../../../miroir'));
// Local external-provider fixture. Native Java workflows and MongoDB remain real.
const http=require('http'),fs=require('fs'),path=require('path');
const assetOrigin=process.env.MIROIR_TEST_ASSET_ORIGIN||'http://127.0.0.1:5174';
const log=path.resolve('../miroir-java/work/e2e/provider-requests.jsonl');fs.mkdirSync(path.dirname(log),{recursive:true});
const server=http.createServer(async(req,res)=>{let chunks=[];for await(const chunk of req)chunks.push(chunk);let body={};try{body=JSON.parse(Buffer.concat(chunks).toString());}catch{}
if(req.method==='GET'&&req.url==='/discover-1.png'){res.writeHead(200,{'Content-Type':'image/png'});fs.createReadStream(path.resolve('frontend/public/discover-1.png')).pipe(res);return;}
fs.appendFileSync(log,JSON.stringify({method:req.method,path:req.url.split('?')[0],at:new Date().toISOString()})+'\n');
const send=(status,data)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(data));};
if(req.url.includes(':embedContent') && JSON.stringify(body).includes('cluster-') && !JSON.stringify(body).includes('force-embedding-failure')) return send(200,{embedding:{values:Array(768).fill(0.01)}});
if(req.url.includes(':embedContent'))return send(429,{error:{code:429,status:'RESOURCE_EXHAUSTED',message:'Local fixture forces catalog fallback; Atlas is not available in this profile.'}});
if(req.url.includes(':generateContent')){
 let payload={};try{payload=JSON.parse(body.contents?.[0]?.parts?.[0]?.text||'{}');}catch{}
 if(!payload.retrievedProducts)return send(200,{candidates:[{content:{parts:[{text:'{}'}]}}]});
 const products=payload.retrievedProducts,top=products.find(p=>p.id==='e2e-top')||products.find(p=>p.category==='Top'),bottom=products.find(p=>p.id==='e2e-bottom')||products.find(p=>p.category==='Bottom');
 if(!top||!bottom)return send(422,{error:{message:'Fixture requires retrieved top and bottom'}});
 const outfit={id:'e2e-outfit',title:'E2E outfit',score:90,items:[{productId:top.id,role:'top'},{productId:bottom.id,role:'bottom'}],whyItMatches:'Deterministic E2E provider fixture'};
 return send(200,{candidates:[{content:{parts:[{text:JSON.stringify({analysis:{bodyShape:'',skinTone:'',styleMatch:'E2E fixture'},outfits:[outfit],recommended_outfit:outfit,alternatives:[],fitWarnings:[],fashionTips:[]})}]}}]});
}
if(req.method==='POST'&&req.url==='/api/v1/task')return send(200,{data:{task_id:'java-e2e-task-'+Date.now(),status:'pending'}});
if(req.method==='GET'&&req.url.startsWith('/api/v1/task/'))return send(200,{data:{task_id:req.url.split('/').at(-1),status:'completed',output:{images:[{url:assetOrigin+'/discover-1.png'}]}}});
return send(404,{message:'Unknown local provider endpoint'});
});server.listen(5020,'127.0.0.1',()=>console.log('Local provider fixtures listening on 5020'));
