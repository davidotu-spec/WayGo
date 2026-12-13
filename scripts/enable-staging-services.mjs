#!/usr/bin/env node
import {createRequire} from 'node:module';
import {parseArgs} from 'node:util';
const require=createRequire(new URL('../functions/package.json',import.meta.url));
const {GoogleAuth}=require('google-auth-library');
const {values}=parseArgs({options:{apply:{type:'boolean',default:false}}});
const project='banjulway';
const serviceIds=['iam.googleapis.com','cloudfunctions.googleapis.com','cloudbuild.googleapis.com','artifactregistry.googleapis.com','run.googleapis.com','secretmanager.googleapis.com','firebaseappcheck.googleapis.com','identitytoolkit.googleapis.com','firebaserules.googleapis.com'];
console.log(JSON.stringify({project,serviceIds,apply:values.apply},null,2));
if(values.apply){
 const client=await new GoogleAuth({scopes:['https://www.googleapis.com/auth/cloud-platform']}).getClient();
 try {
   let operation=(await client.request({url:`https://serviceusage.googleapis.com/v1/projects/${project}/services:batchEnable`,method:'POST',headers:{'x-goog-user-project':project},data:{serviceIds}})).data;
   while(!operation.done){await new Promise(resolve=>setTimeout(resolve,2000));operation=(await client.request({url:`https://serviceusage.googleapis.com/v1/${operation.name}`,headers:{'x-goog-user-project':project}})).data;}
   if(operation.error)throw new Error(operation.error.message);
   console.log('Required staging APIs are enabled.');
 }catch(error){console.error(error.response?.data?.error?.message||error.message);process.exitCode=1;}
}
