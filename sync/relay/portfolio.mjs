import { applyRecord, readRecord } from "../core.mjs";

const maxRequestBytes = 192 * 1024;
const maxRecordBytes = 256 * 1024;
const encoder = new TextEncoder();

function fail(status, message) {
  throw Object.assign(new Error(message), { status });
}

export async function bodyJson(request, maxBytes = maxRequestBytes) {
  if (request.headers.get("Content-Type")?.split(";")[0] !== "application/json") {
    fail(415, "Expected application/json");
  }
  if (Number(request.headers.get("Content-Length")) > maxBytes) fail(413, "Request too large");
  const reader = request.body?.getReader();
  if (!reader) fail(400, "Missing request body");
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let body = "";
  let bytes = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      bytes += value.length;
      if (bytes > maxBytes) {
        await reader.cancel();
        fail(413, "Request too large");
      }
      body += decoder.decode(value, { stream: true });
    }
    const input = JSON.parse(body + decoder.decode());
    if (!input || typeof input !== "object" || Array.isArray(input)) fail(400, "Expected an object");
    return input;
  } catch (error) {
    if (error.status) throw error;
    fail(400, "Invalid JSON");
  }
}

async function load(db, subject) {
  const row = await db.prepare("SELECT record FROM portfolios WHERE subject = ?").bind(subject).first();
  return row ? JSON.parse(row.record) : null;
}

export async function portfolioSnapshot(db, principal) {
  return readRecord(await load(db, principal.subject), principal);
}

export async function commitPortfolio(db, principal, request) {
  const current = await load(db, principal.subject);
  const revision = current?.state.revision ?? 0;
  const { record, result } = applyRecord(current, principal, request, new Date().toISOString());
  if (record === current) return result;
  const serialized = JSON.stringify(record);
  if (encoder.encode(serialized).byteLength > maxRecordBytes) fail(413, "Portfolio storage limit reached");
  const written = await db.prepare(
    "INSERT INTO portfolios(subject, revision, record) VALUES (?, ?, ?) " +
    "ON CONFLICT(subject) DO UPDATE SET revision=excluded.revision, record=excluded.record " +
    "WHERE portfolios.revision = ?",
  ).bind(principal.subject, result.revision, serialized, revision).run();
  if (written.meta.changes !== 1) fail(409, "Portfolio changed. Refresh before submitting again.");
  return result;
}

const proposalOperations = new Set(["holdings.replace", "holdings.merge", "transactions.import", "analysis.save", "plan.replace", "workspace.replace"]);

// Routine ChatGPT saves can add records or fill gaps, never replace existing data.
export async function savePortfolioAdditions(db, principal, input) {
  const {expectedRevision, operation, payload} = input;
  if(!Number.isSafeInteger(expectedRevision)||expectedRevision<0||!payload||typeof payload!=="object")
    fail(400,"Invalid revision or payload");
  const state=await portfolioSnapshot(db,principal);
  if(state.revision!==expectedRevision)fail(409,"Portfolio changed. Refresh the proposal.");
  if(operation==="holdings.replace"){
    if(state.holdings!==null)fail(409,"Existing holdings require review before replacement");
  }else if(operation==="holdings.merge"){
    if(!Array.isArray(payload.holdings))fail(400,"Invalid list");
    const current=new Map((state.holdings?.holdings??[]).map(row=>[row.symbol+"|"+row.currency,row]));
    for(const row of payload.holdings){
      if(!row||typeof row!=="object")fail(400,"Unknown or invalid fields");
      if([...current.values()].some(existing=>existing.symbol===row.symbol&&existing.currency!==row.currency))
        fail(409,"Conflicting holding currency requires review");
      const previous=current.get(row.symbol+"|"+row.currency);
      if(previous&&["quantity","value","cost"].some(field=>previous[field]!=null&&row[field]!=null&&previous[field]!==row[field]))
        fail(409,"Changing an existing holding requires review");
    }
  }else if(!["transactions.import","analysis.save"].includes(operation)){
    fail(400,"Unsupported portfolio operation");
  }
  return commitPortfolio(db,{...principal,scopes:["portfolio:read","portfolio:write"]},
    {expectedRevision,operation,payload,idempotencyKey:crypto.randomUUID()});
}

export async function proposePortfolio(db, principal, input, now) {
  if (!proposalOperations.has(input.operation)) fail(400, "Unsupported portfolio operation");
  const state = await portfolioSnapshot(db, principal);
  const id = crypto.randomUUID();
  const request = {
    idempotencyKey: id, expectedRevision: input.expectedRevision,
    operation: input.operation, payload: input.payload,
  };
  // Validate against the current revision without persisting or exposing a write scope to the caller.
  if (state.revision !== request.expectedRevision) fail(409, "Portfolio changed. Refresh the proposal.");
  const current = await load(db, principal.subject);
  applyRecord(current, { ...principal, scopes: ["portfolio:read", "portfolio:write"] }, request, new Date().toISOString());
  await db.prepare("DELETE FROM portfolio_proposals WHERE subject = ? AND expires <= ?")
    .bind(principal.subject, now).run();
  const insert = await db.prepare(
    "INSERT INTO portfolio_proposals(id,subject,request,expires) SELECT ?,?,?,? " +
    "WHERE (SELECT COUNT(*) FROM portfolio_proposals WHERE subject = ?) < 20",
  ).bind(id, principal.subject, JSON.stringify(request), now + 900, principal.subject).run();
  if (insert.meta.changes !== 1) fail(429, "Too many pending proposals");
  return { id, operation: request.operation, expectedRevision: request.expectedRevision, expiresAt: now + 900 };
}

export async function listProposals(db, subject, now) {
  const result = await db.prepare(
    "SELECT id, request, expires FROM portfolio_proposals " +
    "WHERE subject = ? AND expires > ? AND applied = 0 ORDER BY expires DESC LIMIT 20",
  ).bind(subject, now).all();
  return result.results.map(row => {
    const request = JSON.parse(row.request);
    return { id: row.id, operation: request.operation, expectedRevision: request.expectedRevision, expiresAt: row.expires };
  });
}

export async function loadProposal(db, subject, id, now) {
  if (typeof id !== "string" || !/^[0-9a-f-]{36}$/.test(id)) fail(400, "Invalid proposal");
  const row = await db.prepare("SELECT request, applied FROM portfolio_proposals WHERE id=? AND subject=? AND expires>?")
    .bind(id, subject, now).first();
  if (!row) fail(404, "Proposal missing or expired");
  return { request: JSON.parse(row.request), applied: Boolean(row.applied) };
}

export async function approveProposal(db, principal, id, now) {
  const { request } = await loadProposal(db, principal.subject, id, now);
  const result = await commitPortfolio(db, { ...principal, scopes: ["portfolio:read", "portfolio:write"] }, request);
  await db.prepare("UPDATE portfolio_proposals SET applied=1 WHERE id=? AND subject=?").bind(id, principal.subject).run();
  return result;
}
