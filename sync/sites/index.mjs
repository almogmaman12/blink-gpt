import { applyRecord, readRecord } from "../core.mjs";

const tools = [
  {
    name: "get_sync_test_portfolio",
    description: "Read the owner's synthetic synchronization test portfolio.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
  {
    name: "write_sync_test_record",
    description: "Write a fixed synthetic test transaction. Only use when the owner requests a sync test. Takes no financial data.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
];

const headers = { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" };

function json(value, status = 200) {
  return Response.json(value, { status, headers });
}

async function read(db, subject) {
  const row = await db.prepare(
    "SELECT record FROM synthetic_portfolios WHERE subject = ?",
  ).bind(subject).first();
  return row ? JSON.parse(row.record) : null;
}

async function writeFixture(db, principal) {
  const current = await read(db, principal.subject);
  const reference = "synthetic-" + principal.client;
  if (current?.state.transactions.some(row => row.reference === reference)) {
    return readRecord(current, principal);
  }

  const revision = current?.state.revision ?? 0;
  const { record } = applyRecord(current, principal, {
    idempotencyKey: reference + "-fixture-v1",
    expectedRevision: revision,
    operation: "transactions.import",
    payload: { transactions: [{
      reference, type: "deposit", date: "2026-01-01", amount: "1", currency: "USD",
    }] },
  }, new Date().toISOString());

  const result = await db.prepare(
    "INSERT INTO synthetic_portfolios(subject, revision, record) VALUES (?, ?, ?) " +
    "ON CONFLICT(subject) DO UPDATE SET revision = excluded.revision, record = excluded.record " +
    "WHERE synthetic_portfolios.revision = ?",
  ).bind(principal.subject, record.state.revision, JSON.stringify(record), revision).run();

  if (result.meta.changes !== 1) {
    throw Object.assign(new Error("Revision conflict. Retry the synthetic check."), { status: 409 });
  }

  return readRecord(record, principal);
}

async function rpc(request, db, subject) {
  const length = Number(request.headers.get("Content-Length"));
  if (length > 8192) return json({ error: "Request too large" }, 413);
  let input;
  try {
    const decoder = new TextDecoder("utf-8", { fatal: true });
    const reader = request.body.getReader();
    let size = 0;
    let raw = "";
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.length;
      if (size > 8192) {
        await reader.cancel();
        return json({ error: "Request too large" }, 413);
      }
      raw += decoder.decode(value, { stream: true });
    }
    input = JSON.parse(raw + decoder.decode());
  } catch {
    return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Invalid JSON" } });
  }
  const id = input?.id ?? null;
  const reply = result => json({ jsonrpc: "2.0", id, result });
  const error = (code, message) => json({ jsonrpc: "2.0", id, error: { code, message } });
  if (input?.jsonrpc !== "2.0" || typeof input.method !== "string") return error(-32600, "Invalid request");
  if (input.method === "server/discover") {
    return reply({ supportedVersions: ["2026-07-28"], capabilities: { tools: {} } });
  }
  if (input.method === "tools/list") return reply({ tools });
  if (input.method !== "tools/call") return error(-32601, "Method not found");
  const name = input.params?.name;
  const args = input.params?.arguments ?? {};
  if (!tools.some(tool => tool.name === name) || typeof args !== "object" ||
      Array.isArray(args) || Object.keys(args).length) {
    return error(-32602, "Unknown tool or unexpected arguments");
  }
  if (!subject) return error(-32001, "ChatGPT identity required");
  const principal = { subject, client: "chatgpt", scopes: ["portfolio:read", "portfolio:write"] };
  try {
    const state = name === "get_sync_test_portfolio"
      ? readRecord(await read(db, subject), principal)
      : await writeFixture(db, principal);
    return reply({ content: [{ type: "text", text: JSON.stringify(state) }] });
  } catch (cause) {
    return reply({ isError: true, content: [{ type: "text", text: errorMessage(cause) }] });
  }
}

function errorMessage(cause) {
  return cause.status === 409 ? cause.message : "Synchronization unavailable";
}

function page(state) {
  const chatgpt = state.transactions.some(row => row.reference === "synthetic-chatgpt");
  return new Response(`<!doctype html>
<html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Blink GPT 2.0</title>
<style>
:root{color-scheme:dark;font-family:system-ui,sans-serif;background:#101719;color:#e1ede9}
main{max-width:38rem;margin:10vh auto;padding:1.5rem}
h1{font-size:clamp(2.4rem,9vw,4rem);letter-spacing:-.06em;margin:0}
section{background:#182527;border:1px solid #33494a;border-radius:1.25rem;padding:1.5rem;margin-top:2rem}
p{line-height:1.55}
</style>
<main><h1>Blink GPT 2.0</h1><p>Private synchronization test using synthetic data.</p>
<section><strong>Portfolio revision ${state.revision}</strong>
<p>${state.transactions.length} synthetic transactions. ChatGPT fixture ${chatgpt ? "received" : "pending"}.</p>
</section></main></html>`, {
    headers: { ...headers, "Content-Type": "text/html; charset=utf-8",
      "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; form-action 'none'" },
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const subject = request.headers.get("oai-authenticated-user-id");
    if (url.pathname === "/mcp" && request.method === "POST") {
      return rpc(request, env.DB, subject);
    }
    if (!subject) return json({ error: "ChatGPT identity required" }, 401);
    const principal = { subject, client: "chatgpt", scopes: ["portfolio:read"] };
    try {
      if (url.pathname === "/" && request.method === "GET") {
        return page(readRecord(await read(env.DB, subject), principal));
      }
      if (url.pathname === "/api/v1/portfolio" && request.method === "GET") {
        return json(readRecord(await read(env.DB, subject), principal));
      }
      return json({ error: "Not found" }, 404);
    } catch (cause) {
      return json({ error: errorMessage(cause) }, 503);
    }
  },
};
