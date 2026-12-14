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
  console.log("8 worker assertions passed, including SQLite reopen and concurrent writes");
} finally {
  sql.close();
  rmSync(directory, { recursive: true, force: true });
}
