function fail(status,message){throw Object.assign(new Error(message),{status});}

function clone(x){return JSON.parse(JSON.stringify(x));}

function exact(o,keys){if(!o||typeof o!=="object"||Array.isArray(o)||Object.keys(o).some(k=>!keys.includes(k)))fail(400,"Unknown or invalid fields");}

function string(x,max=200){if(typeof x!=="string"||!x.trim()||x.length>max)fail(400,"Invalid text");return x;}

function decimal(x,signed=false){if(typeof x!=="string"||!(/^-?(0|[1-9]\d{0,17})(\.\d{1,12})?$/.test(x))||(!signed&&x.startsWith("-")))fail(400,"Expected decimal string");return x;}

function currency(x){if(!["USD","ILS","UNKNOWN"].includes(x))fail(400,"Unsupported currency");return x;}

function ticker(x){if(typeof x!=="string"||!/^[A-Z0-9][A-Z0-9.-]{0,19}$/.test(x))fail(400,"Invalid symbol");return x;}

function date(x){if(typeof x!=="string"||!/^\d{4}-\d{2}-\d{2}$/.test(x)||!Number.isFinite(Date.parse(x))||new Date(x).toISOString().slice(0,10)!==x)fail(400,"Invalid date");return x;}

function list(x,max){if(!Array.isArray(x)||x.length>max)fail(400,"Invalid list");return x;}

function optionalDecimal(o,k,signed=false){return o[k]===undefined||o[k]===null?null:decimal(o[k],signed);}

function validate(kind,input){
 if(kind==="holdings.replace"||kind==="holdings.merge"){
  exact(input,["asOf","holdings","source",...(kind==="holdings.replace"?["metrics"]:[])]);const seen=new Set();const metadata={};
  if(input.metrics!=null){
   exact(input.metrics,["currency","securitiesValue","dailyChange","dailyChangePercent","sincePurchaseChange","sincePurchasePercent"]);
   const cc=currency(input.metrics.currency);
   if(cc==="UNKNOWN")fail(400,"Unsupported currency");
   const fields=["securitiesValue","dailyChange","dailyChangePercent","sincePurchaseChange","sincePurchasePercent"];
   metadata.metrics={currency:cc};
   for(const field of fields)if(input.metrics[field]!=null)metadata.metrics[field]=decimal(input.metrics[field],field!=="securitiesValue");
   if(Object.keys(metadata.metrics).length===1)fail(400,"No recorded portfolio measurements");
  }
  return {...metadata,asOf:date(input.asOf),source:string(input.source),holdings:list(input.holdings,500).map(h=>{exact(h,["symbol","quantity","value","cost","currency"]);const symbol=ticker(h.symbol),cc=currency(h.currency),key=symbol+"|"+cc;if(seen.has(key))fail(400,"Duplicate position");seen.add(key);const quantity=optionalDecimal(h,"quantity"),value=optionalDecimal(h,"value");if(quantity===null&&value===null)fail(400,"Holding requires a quantity or recorded value");return {symbol,quantity,value,cost:optionalDecimal(h,"cost"),currency:cc};})};
 }
 if(kind==="transactions.import"){
  exact(input,["transactions"]);return {transactions:list(input.transactions,1000).map(t=>{exact(t,["reference","date","type","symbol","quantity","amount","averagePrice","fee","cashBalance","currency"]);if(!["buy","sell","deposit","withdrawal","dividend","fee","tax","credit","other"].includes(t.type))fail(400,"Invalid transaction type");const trading=t.type==="buy"||t.type==="sell";if(trading&&(!t.symbol||t.quantity==null))fail(400,"Trade needs symbol and quantity");return {reference:string(t.reference,200),date:date(t.date),type:t.type,symbol:t.symbol==null||t.symbol===""?null:ticker(t.symbol),quantity:optionalDecimal(t,"quantity"),amount:optionalDecimal(t,"amount",true),averagePrice:optionalDecimal(t,"averagePrice"),fee:optionalDecimal(t,"fee",true),cashBalance:optionalDecimal(t,"cashBalance",true),currency:currency(t.currency)};})};
 }
 if(kind==="analysis.save"){
  exact(input,["id","asOf","summary","findings","risks","actions","sources","basedOnRevision"]);const result={id:string(input.id,100),asOf:date(input.asOf),summary:string(input.summary,30000),basedOnRevision:input.basedOnRevision,reviewStatus:"unverified AI output"};if(!Number.isSafeInteger(result.basedOnRevision)||result.basedOnRevision<0)fail(400,"Invalid analysis revision");for(const k of ["findings","risks","actions","sources"])result[k]=list(input[k]??[],100).map(s=>string(s,5000));return result;
 }
 if(kind==="workspace.replace"){
  exact(input,["profile","watchlist","calendar","goals","journal"]);
  const profile=input.profile??{};exact(profile,["baseCurrency","horizon","riskPreference"]);
  const rated={baseCurrency:currency(profile.baseCurrency??"USD"),
   horizon:profile.horizon==null?null:string(profile.horizon,200),
   riskPreference:profile.riskPreference==null?null:string(profile.riskPreference,200)};
  const watchlist=[...new Set(list(input.watchlist??[],100).map(ticker))];
  const calendar=list(input.calendar??[],100).map(event=>{
   exact(event,["date","title","source"]);return {date:date(event.date),title:string(event.title),source:string(event.source,500)};
  });
  const goals=list(input.goals??[],50).map(goal=>{
   exact(goal,["title","currency","targetAmount","targetDate"]);return {title:string(goal.title),currency:currency(goal.currency),targetAmount:decimal(goal.targetAmount),targetDate:goal.targetDate==null?null:date(goal.targetDate)};
  });
  const journal=list(input.journal??[],100).map(entry=>{
   exact(entry,["date","text"]);return {date:date(entry.date),text:string(entry.text,2000)};
  });
  return {profile:rated,watchlist,calendar,goals,journal};
 }
 if(kind==="plan.replace"){
  exact(input,["currency","monthlyBudget","targets","excluded"]);const seen=new Set();let sum=0;const targets=list(input.targets,100).map(t=>{exact(t,["symbol","basisPoints"]);const symbol=ticker(t.symbol);if(seen.has(symbol)||!Number.isInteger(t.basisPoints)||t.basisPoints<0||t.basisPoints>10000)fail(400,"Invalid allocation");seen.add(symbol);sum+=t.basisPoints;return {symbol,basisPoints:t.basisPoints};});if(targets.length&&sum!==10000)fail(400,"Allocation must sum to 10000 basis points");return {currency:currency(input.currency),monthlyBudget:decimal(input.monthlyBudget),targets,excluded:[...new Set(list(input.excluded??[],100).map(ticker))]};
 }
 fail(400,"Unsupported operation");
}

function summarizeSnapshot(snapshot){
 const totals=new Map();
 let missing=0;
 for(const row of snapshot.holdings){
  if(row.currency==="UNKNOWN"||row.value==null){missing++;continue;}
  const [whole,fraction=""]=row.value.split(".");
  const amount=BigInt(whole)*1_000_000_000_000n+BigInt(fraction.padEnd(12,"0"));
  totals.set(row.currency,(totals.get(row.currency)??0n)+amount);
 }
 return {asOf:snapshot.asOf,source:snapshot.source,missing,
  totals:Object.fromEntries([...totals].map(([currency,total])=>{
   const digits=total.toString().padStart(13,"0"),fraction=digits.slice(-12).replace(/0+$/,"");
   return [currency,digits.slice(0,-12)+(fraction?"."+fraction:"")];
  }))};
}

function empty(){return {schema:"blink-gpt.sync.v1",revision:0,holdings:null,transactions:[],analyses:[],plan:null};}

function stable(x){if(Array.isArray(x))return "["+x.map(stable).join(",")+"]";if(x&&typeof x==="object")return "{"+Object.keys(x).sort().map(k=>JSON.stringify(k)+":"+stable(x[k])).join(",")+"}";return JSON.stringify(x);}

function principal(p,write=false){if(!p||typeof p.subject!=="string"||!p.subject||!["android","chatgpt"].includes(p.client)||!Array.isArray(p.scopes)||!p.scopes.includes("portfolio:read")||(write&&!p.scopes.includes("portfolio:write")))fail(403,"Access denied");return p;}

function newRecord(){return {state:empty(),receipts:{},audit:[]};}

function readRecord(record,p){principal(p);return clone(record?.state??empty());}

function applyRecord(record,p,request,now){
 principal(p,true);exact(request,["idempotencyKey","expectedRevision","operation","payload"]);
 if(typeof request.idempotencyKey!=="string"||!/^[A-Za-z0-9_-]{16,100}$/.test(request.idempotencyKey)||!Number.isSafeInteger(request.expectedRevision)||request.expectedRevision<0)fail(400,"Invalid revision or idempotency key");
 const payload=validate(request.operation,request.payload);const fingerprint=stable({operation:request.operation,payload,expectedRevision:request.expectedRevision});const original=record??newRecord(),key=request.idempotencyKey;
 if(Object.hasOwn(original.receipts,key)){const receipt=original.receipts[key];if(receipt.fingerprint!==fingerprint)fail(409,"Idempotency key reused with different payload");return {record:original,result:clone(receipt.result)};}
 if(request.expectedRevision!==original.state.revision)fail(409,"Revision conflict; refresh and review");
 const out=clone(original),state=out.state;
 switch(request.operation){
 case "holdings.replace":
 case "holdings.merge":{
  const previous=state.holdings;
  if(previous&&payload.asOf<previous.asOf)fail(409,"Snapshot is older than the saved holdings");
  const partial=request.operation==="holdings.merge";
  if(partial&&!payload.holdings.length)fail(400,"Partial holdings import is empty");
  const keyOf=row=>row.symbol+"|"+row.currency;
  const oldRows=new Map((previous?.holdings??[]).map(row=>[keyOf(row),row]));
  const history=state.holdingsHistory??[];
  if(previous&&!previous.partial&&!previous.mixedValuations&&!history.some(snapshot=>snapshot.asOf===previous.asOf))history.push(summarizeSnapshot(previous));
  const rows=payload.holdings.map(row=>{
   const old=oldRows.get(keyOf(row));
   oldRows.delete(keyOf(row));
   const retained={...row};
   for(const field of ["quantity","value","cost"]){
    if(row[field]!=null){retained[field+"AsOf"]=payload.asOf;retained[field+"Source"]=payload.source;}
    else if(old?.[field]!=null){retained[field]=old[field];retained[field+"AsOf"]=old[field+"AsOf"]??previous.asOf;retained[field+"Source"]=old[field+"Source"]??previous.source;}
   }
   return retained;
  });
  if(partial)for(const old of oldRows.values()){
   const retained={...old};
   for(const field of ["quantity","value","cost"])if(old[field]!=null){retained[field+"AsOf"]??=previous.asOf;retained[field+"Source"]??=previous.source;}
   rows.push(retained);
  }
  if(rows.length>500)fail(400,"Invalid list");
  const mixedValuations=rows.some(row=>row.value!=null&&row.valueAsOf!==payload.asOf);
  const {metrics,...snapshot}=payload;
  state.holdings={...snapshot,holdings:rows,partial,mixedValuations};
  if(metrics){
   const old=state.holdingsMetrics;
   const earlier=old?.asOf===payload.asOf&&old.currency===metrics.currency?old:{};
   state.holdingsMetrics={...earlier,...metrics,asOf:payload.asOf,source:payload.source};
  }
  // Partial observations and carried-forward values are not complete historical balances.
  if(!partial&&!mixedValuations)
   state.holdingsHistory=[...history.filter(snapshot=>snapshot.asOf!==payload.asOf),summarizeSnapshot(state.holdings)]
    .sort((a,b)=>a.asOf.localeCompare(b.asOf)).slice(-120);
  else state.holdingsHistory=history.slice(-120);
  break;
 }
 case "transactions.import":{
  const refs=new Map(state.transactions.map(t=>[t.reference,stable(t)]));for(const t of payload.transactions){if(refs.has(t.reference)){if(refs.get(t.reference)!==stable(t))fail(409,"Conflicting transaction reference");continue;}state.transactions.push(t);refs.set(t.reference,stable(t));}break;
 }
 case "analysis.save":if(payload.basedOnRevision>state.revision)fail(400,"Analysis refers to future revision");if(state.analyses.some(a=>a.id===payload.id))fail(409,"Analysis ID exists");state.analyses.push(payload);break;
 case "plan.replace":state.plan=payload;break;
 case "workspace.replace":state.workspace=payload;break;
 }
 state.revision++;const result={revision:state.revision,operation:request.operation};out.receipts[key]={fingerprint,result};out.audit.push({revision:state.revision,operation:request.operation,client:p.client,at:now});return {record:out,result:clone(result)};
}

class MemoryTestStore{
 constructor(){this.records=new Map();}
 read(p){principal(p);return readRecord(this.records.get(p.subject),p);}
 write(p,request,now="2026-01-01T00:00:00Z"){principal(p,true);const x=applyRecord(this.records.get(p.subject),p,request,now);this.records.set(p.subject,x.record);return x.result;}
}

export {empty,newRecord,readRecord,applyRecord,MemoryTestStore};
