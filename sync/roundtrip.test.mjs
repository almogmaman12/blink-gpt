import {MemoryTestStore} from "./core.mjs";
function runTests(){
 const store=new MemoryTestStore(), chat={subject:"synthetic-user",client:"chatgpt",scopes:["portfolio:read","portfolio:write"]},android={...chat,client:"android"},other={...chat,subject:"other"},readOnly={...android,scopes:["portfolio:read"]};let count=0;
 function assert(ok,label){if(!ok)throw Error(label);count++;}
 function rejects(fn,status){let found=false;try{fn();}catch(e){found=e.status===status;}assert(found,"Expected "+status);}
 const req={idempotencyKey:"synthetic_write_01",expectedRevision:0,operation:"holdings.replace",payload:{asOf:"2026-01-01",source:"synthetic fixture",holdings:[{symbol:"DEMO",quantity:"2.5",value:"100.00",cost:"90",currency:"USD"}]}};
 assert(store.write(chat,req).revision===1,"Chat writes");
 assert(store.read(android).holdings.holdings[0].quantity==="2.5","Android reads ChatGPT write");
 assert(store.write(chat,req).revision===1,"Retry idempotent");
 rejects(()=>store.write(chat,{...req,payload:{...req.payload,source:"changed"}}),409);
 const tx={reference:"synthetic-row-1",date:"2026-01-01",type:"buy",symbol:"DEMO",quantity:"1",amount:"-40",currency:"USD"};
 const importReq={idempotencyKey:"synthetic_write_02",expectedRevision:1,operation:"transactions.import",payload:{transactions:[tx]}};
 assert(store.write(android,importReq).revision===2,"Android writes");
 assert(store.read(chat).transactions.length===1,"ChatGPT reads Android write");
 rejects(()=>store.write(chat,{...req,idempotencyKey:"synthetic_write_03"}),409);
 assert(store.write(android,{...importReq,idempotencyKey:"synthetic_write_04",expectedRevision:2}).revision===3,"Repeat import");
 assert(store.read(chat).transactions.length===1,"Duplicate row removed");
 rejects(()=>store.write(android,{...importReq,idempotencyKey:"synthetic_write_05",expectedRevision:3,payload:{transactions:[{...tx,amount:"-41"}]}}),409);
 assert(store.read(other).revision===0,"Tenant isolation");
 rejects(()=>store.read(null),403);
 rejects(()=>store.write(readOnly,{...req,expectedRevision:3}),403);
 rejects(()=>store.write(chat,{...req,idempotencyKey:"synthetic_write_06",expectedRevision:3,payload:{...req.payload,holdings:[{...req.payload.holdings[0],quantity:2.5}]}}),400);
 const analysis={idempotencyKey:"synthetic_write_07",expectedRevision:3,operation:"analysis.save",payload:{id:"test-analysis",asOf:"2026-01-01",summary:"Synthetic analysis",basedOnRevision:3,actions:["Review data"]}};
 assert(store.write(chat,analysis).revision===4,"Save analysis");
 assert(store.read(android).analyses[0].reviewStatus==="unverified AI output","Analysis visible");
 assert(store.read(android).holdings.holdings[0].quantity==="2.5","Analysis cannot alter holdings");
 rejects(()=>store.write(chat,{...analysis,idempotencyKey:"synthetic_write_08",expectedRevision:4,payload:{...analysis.payload,holdings:[]}}),400);
 assert(store.read(chat).revision===4,"Rejected writes atomic");
 const plan={idempotencyKey:"synthetic_write_09",expectedRevision:4,operation:"plan.replace",payload:{currency:"USD",monthlyBudget:"100",targets:[{symbol:"DEMO",basisPoints:6000},{symbol:"TEST",basisPoints:4000}],excluded:[]}};
 assert(store.write(android,plan).revision===5,"Plan write");
 assert(store.read(chat).plan.monthlyBudget==="100","Plan round trip");
 rejects(()=>store.write(chat,{...plan,idempotencyKey:"synthetic_write_10",expectedRevision:5,payload:{...plan.payload,targets:[{symbol:"DEMO",basisPoints:9999}]}}),400);
 return count;
}
console.log(`${runTests()} synthetic assertions passed`);
