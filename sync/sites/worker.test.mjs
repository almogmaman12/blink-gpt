import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import worker from "./index.mjs";

const directory = mkdtempSync(join(tmpdir(), "blink-sync-"));
const path = join(directory, "sync.sqlite");
let sql = new DatabaseSync(path);

const env = { DB: { prepare(statement) {
  return { bind(...args) {
    return {
      first: async () => sql.prepare(statement).get(...args),
      run: async () => ({ meta: sql.prepare(statement).run(...args) }),
    };
  } };
} } };

async function request(path, subject, body) {
  const headers = subject ? { "oai-authenticated-user-id": subject } : {};
  const response = await worker.fetch(new Request("https://blink.example" + path, {
    headers, ...(body === undefined ? {} : { method: "POST", body: JSON.stringify(body) }),
  }), env);
  return { status: response.status, body: await response.json() };
}

async function tool(name, subject, args = {}) {
  const response = await request("/mcp", subject, {
    jsonrpc: "2.0", id: 1, method: "tools/call", params: { name, arguments: args },
  });
  return response.body;
}

try {
  sql.exec(readFileSync(new URL("./drizzle/0000_sync.sql", import.meta.url), "utf8"));
  assert.equal((await request("/api/v1/portfolio")).status, 401);
  assert.equal((await tool("get_sync_test_portfolio")).error.code, -32001);
  assert.equal((await tool("write_sync_test_record", "owner", { data: "unexpected" })).error.code, -32602);
  const parallel = await Promise.all([
    tool("write_sync_test_record", "owner"),
    tool("write_sync_test_record", "owner"),
  ]);
  assert.equal(parallel.filter(result => result.result.isError === true).length, 1);
  assert.equal((await request("/api/v1/portfolio", "owner")).body.transactions[0].reference, "synthetic-chatgpt");
  assert.equal((await tool("write_sync_test_record", "owner")).result.isError, undefined);
  assert.equal((await request("/api/v1/portfolio", "another-owner")).body.revision, 0);
  sql.close();
  sql = new DatabaseSync(path);
  const persisted = await tool("get_sync_test_portfolio", "owner");
  assert.equal(JSON.parse(persisted.result.content[0].text).revision, 1);
  const pairingEnv = { ...env, BLINK_SITE_KEY: "local-test-key", BLINK_RELAY_ORIGIN: "https://relay.example" };
  const pairUrl = "https://blink.example/pair-test?challenge=" + "A".repeat(43);
  const page = await worker.fetch(new Request(pairUrl, {
    headers: { "oai-authenticated-user-id": "owner" },
  }), pairingEnv);
  const markup = await page.text();
  const body = new URLSearchParams({
    expires: markup.match(/name="expires" value="([^"]+)"/)[1],
    proof: markup.match(/name="proof" value="([^"]+)"/)[1],
  });
  const post = (url, subject, fields) => worker.fetch(new Request(url, {
    method: "POST", headers: { "oai-authenticated-user-id": subject, Origin: "null" },
    body: fields,
  }), pairingEnv);
  const originalFetch = globalThis.fetch;
  let approvals = 0;
  globalThis.fetch = async (url, options) => {
    approvals++;
    assert.equal(url.pathname, "/site/approve");
    assert.equal(options.headers["X-Blink-Site-Subject"], "owner");
    return Response.json({ approved: true });
  };
  try {
    assert.equal((await post(pairUrl, "other", body)).status, 403);
    assert.equal((await post(pairUrl.replace(/A+$/, "B".repeat(43)), "owner", body)).status, 403);
    assert.equal((await post(pairUrl, "owner", new URLSearchParams())).status, 403);
    assert.equal((await post(pairUrl, "owner", body)).status, 200);
    assert.equal(approvals, 1);
  } finally {
    globalThis.fetch = originalFetch;
  }
  console.log("Worker assertions passed, including signed mobile approval, SQLite reopen and concurrent writes");
} finally {
  sql.close();
  rmSync(directory, { recursive: true, force: true });
}
