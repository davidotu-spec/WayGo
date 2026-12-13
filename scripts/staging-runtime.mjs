#!/usr/bin/env node
import {createRequire} from 'node:module';
import {parseArgs} from 'node:util';
process.on('uncaughtException',error=>{console.error(error.response?.data?.error?.message||error.message||'Runtime setup failed.');process.exit(1);});
const require=createRequire(new URL('../functions/package.json',import.meta.url));
const {GoogleAuth}=require('google-auth-library');
const {values}=parseArgs({options:{apply:{type:'boolean',default:false}}});
const project='banjulway',account=`waygo-backend@${project}.iam.gserviceaccount.com`,role=`projects/${project}/roles/WayGoRuntimeAuthUsers`;
const requiredPermissions=['firebaseauth.users.get','firebaseauth.users.update'];
const bindings=[{role:'roles/datastore.user',members:[`serviceAccount:${account}`]},{role,members:[`serviceAccount:${account}`]}];
const client=await new GoogleAuth({scopes:['https://www.googleapis.com/auth/cloud-platform']}).getClient();
async function request(url,method='GET',data){
 try {return await client.request({url,method,data,headers:{'x-goog-user-project':project},retry:false});}
 catch(error){if(error.response?.status===404)return {status:404};throw error;}
}
const allowed=await request(`https://cloudresourcemanager.googleapis.com/v1/projects/${project}:testIamPermissions`,'POST',{
 permissions:['iam.serviceAccounts.create','iam.roles.create','resourcemanager.projects.getIamPolicy','resourcemanager.projects.setIamPolicy','cloudfunctions.functions.create','serviceusage.services.enable','firebaseauth.users.get','firebaseauth.users.update']});
console.log(JSON.stringify({project,account,customRole:{name:role,includedPermissions:requiredPermissions},bindings,allowedPermissions:allowed.data.permissions||[],apply:values.apply},null,2));
if(values.apply){
 const accountResource=await request(`https://iam.googleapis.com/v1/projects/${project}/serviceAccounts/${account}`);
 if(accountResource.status===404)await request(`https://iam.googleapis.com/v1/projects/${project}/serviceAccounts`,'POST',{accountId:'waygo-backend',serviceAccount:{displayName:'WayGo secure ride backend'}});
 let existing=await request(`https://iam.googleapis.com/v1/${role}`);
 if(existing.status===404)existing=await request(`https://iam.googleapis.com/v1/projects/${project}/roles`,'POST',{roleId:'WayGoRuntimeAuthUsers',role:{title:'WayGo runtime Auth user access',description:'Lookup and update users for verified, authorized driver review. No Auth configuration, deletion or user creation.',includedPermissions:requiredPermissions,stage:'GA'}});
 if(existing.data.includedPermissions?.some(p=>!requiredPermissions.includes(p))||requiredPermissions.some(p=>!existing.data.includedPermissions?.includes(p)))throw new Error('The existing custom role is broader than expected. Refusing to grant it.');
 const response=await request(`https://cloudresourcemanager.googleapis.com/v1/projects/${project}:getIamPolicy`,'POST',{options:{requestedPolicyVersion:3}});
 const policy=response.data;
 for(const binding of bindings){let target=policy.bindings.find(b=>b.role===binding.role&&!b.condition);if(!target){target={role:binding.role,members:[]};policy.bindings.push(target);}if(!target.members.includes(binding.members[0]))target.members.push(binding.members[0]);}
 await request(`https://cloudresourcemanager.googleapis.com/v1/projects/${project}:setIamPolicy`,'POST',{policy});
 console.log('Runtime identity configured. No service-account key was created.');
}
