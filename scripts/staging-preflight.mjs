import {createRequire} from 'node:module';
const require=createRequire(new URL('../functions/package.json',import.meta.url));
const {GoogleAuth}=require('google-auth-library');
const client=await new GoogleAuth({scopes:['https://www.googleapis.com/auth/cloud-platform']}).getClient();
async function read(url){
  try {const result=await client.request({url,retry:true,headers:{"x-goog-user-project":"banjulway"}});return {status:result.status,data:result.data};}
  catch(error){const detail=error.response?.data?.error;return {status:error.response?.status||error.code||'network_error',data:null,reason:detail?.details?.find(x=>x.reason)?.reason||detail?.status||'unknown',message:detail?.message||''};}
}
const project='banjulway';
const [metadata,billing,account,config]=await Promise.all([
 read(`https://cloudresourcemanager.googleapis.com/v1/projects/${project}`),
 read(`https://cloudbilling.googleapis.com/v1/projects/${project}/billingInfo`),
 read(`https://iam.googleapis.com/v1/projects/${project}/serviceAccounts/waygo-backend@${project}.iam.gserviceaccount.com`),
 read(`https://identitytoolkit.googleapis.com/admin/v2/projects/${project}/config`)
]);
console.log(JSON.stringify({project:metadata.data?{projectId:metadata.data.projectId,name:metadata.data.name,number:metadata.data.projectNumber,state:metadata.data.lifecycleState}:{status:metadata.status},
 billing:{status:billing.status,enabled:billing.data?.billingEnabled??null,reason:billing.reason,message:billing.message},runtimeAccount:{status:account.status,exists:account.status===200},
 authentication:{status:config.status,emailEnabled:config.data?.signIn?.email?.enabled??null,phoneEnabled:config.data?.signIn?.phoneNumber?.enabled??null,reason:config.reason,message:config.message}},null,2));
