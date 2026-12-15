const fs=require('fs'),path=require('path'),{createRequire}=require('module'),{pathToFileURL}=require('url');
const root=path.resolve(__dirname,'..'),source=path.resolve(root,'../miroir'),req=createRequire(path.join(source,'backend/package.json'));
Object.assign(process.env,req('dotenv').parse(fs.readFileSync(path.join(source,'backend/.env'))));
(async()=>{const state=JSON.parse(fs.readFileSync(path.join(root,'work/live-provider-state.json')));if(!state.piapiTaskId)throw new Error('No existing live task to inspect');const {getPiApiTaskStatus}=await import(pathToFileURL(path.join(source,'backend/modules/styling/infrastructure/piapi.js')).href);const response=await getPiApiTaskStatus(state.piapiTaskId,0);
const report={at:new Date().toISOString(),status:response.data?.status,outputPresent:!!response.data?.output,errorCode:response.data?.error?.code||null,source:'Existing Node adapter, same already-created Java task'};
fs.writeFileSync(path.join(root,'work/live-node-piapi.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report,null,2));})().catch(e=>{console.error('Existing-task status check failed ('+e.name+'); no additional task was created');process.exitCode=1;});
