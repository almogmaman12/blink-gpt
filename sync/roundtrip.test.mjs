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
 const first={idempotencyKey:"synthetic_merge_01",expectedRevision:5,operation:"holdings.merge",payload:{asOf:"2026-01-02",source:"partial screenshot",holdings:[
  {symbol:"TEST",value:"10",currency:"USD"},{symbol:"DEMO",value:"110",currency:"USD"}]}};
 assert(store.write(chat,first).revision===6,"Partial holdings import");
 let updated=store.read(android);
 let position=updated.holdings.holdings.find(row=>row.symbol==="DEMO");
 assert(updated.holdings.partial&&updated.holdings.holdings.length===2,"Partial import retains independent holdings");
 assert(position.quantity==="2.5"&&position.cost==="90"&&position.value==="110","Only observed fields replace old fields");
 assert(position.quantityAsOf==="2026-01-01"&&position.valueAsOf==="2026-01-02","Field dates distinguish old and new observations");
 assert(updated.holdingsHistory.length===1&&updated.transactions.length===1&&updated.plan.monthlyBudget==="100","Partial observations are not history; existing portfolio resources survive");
 rejects(()=>store.write(chat,{...first,idempotencyKey:"synthetic_merge_02",expectedRevision:6,payload:{...first.payload,asOf:"2026-01-01"}}),409);
 const full={...first,idempotencyKey:"synthetic_merge_03",expectedRevision:6,operation:"holdings.replace",payload:{...first.payload,asOf:"2026-01-03",metrics:{currency:"USD",dailyChange:"-0.50",dailyChangePercent:"-0.3",sincePurchaseChange:"2.00"},holdings:[{symbol:"DEMO",value:"112",currency:"USD"}]}};
 assert(store.write(chat,full).revision===7,"Reviewed full replacement");
 updated=store.read(android);
 assert(!updated.holdings.partial&&updated.holdings.holdings.length===1&&updated.holdings.holdings[0].quantity==="2.5","Full replacement removes out-of-snapshot rows and keeps known fields on matching rows");
 assert(updated.holdingsMetrics.dailyChange==="-0.50"&&updated.holdingsMetrics.sincePurchaseChange==="2.00"&&!Object.hasOwn(updated.holdingsMetrics,"sincePurchasePercent"),"Only recorded brokerage measurements are saved");
 return count;
}
console.log(`${runTests()} synthetic assertions passed`);
