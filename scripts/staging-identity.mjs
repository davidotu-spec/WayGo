import {createRequire} from 'node:module';
const require=createRequire(new URL('../functions/package.json',import.meta.url));
const {GoogleAuth}=require('google-auth-library');
const {initializeApp,applicationDefault}=require('firebase-admin/app');
const {getAuth}=require('firebase-admin/auth');
const client=await new GoogleAuth({scopes:['https://www.googleapis.com/auth/cloud-platform']}).getClient();
async function read(url){try{return {status:200,data:(await client.request({url,headers:{'x-goog-user-project':'banjulway'}})).data};}catch(error){return {status:error.response?.status||0};}}
const [principal,google,integrity]=await Promise.all([
 read('https://www.googleapis.com/oauth2/v2/userinfo'),
 read('https://identitytoolkit.googleapis.com/admin/v2/projects/banjulway/defaultSupportedIdpConfigs/google.com'),
 read('https://firebaseappcheck.googleapis.com/v1/projects/70054013320/apps/1:70054013320:android:e3a90846ecbd66338f323d/playIntegrityConfig')
]);
let user;
if(principal.data?.email){initializeApp({projectId:'banjulway',credential:applicationDefault()});try{user=await getAuth().getUserByEmail(principal.data.email);}catch(error){if(error.code!=='auth/user-not-found')throw error;}}
console.log(JSON.stringify({signedInEmail:principal.data?.email||null,matchingFirebaseUser:user?{uid:user.uid,emailVerified:user.emailVerified,role:user.customClaims?.role||'PASSENGER'}:null,
 googleSignIn:{status:google.status,enabled:google.data?.enabled??null},playIntegrity:{status:integrity.status,configured:integrity.status===200}},null,2));
