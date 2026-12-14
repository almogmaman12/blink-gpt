import assert from "node:assert/strict";
import { createHash, randomBytes } from "node:crypto";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import relay from "./worker.mjs";

const directory = mkdtempSync(join(tmpdir(), "blink-relay-"));
const database = join(directory, "relay.sqlite");
let sql = new DatabaseSync(database);
const siteKey = randomBytes(32).toString("base64url");
const owner = { "X-Blink-Site-Key": siteKey, "X-Blink-Site-Subject": "owner" };
const env = { BLINK_SITE_KEY: siteKey, DB: { prepare(statement) {
  return { bind(...args) {
    return {
      first: async () => sql.prepare(statement).get(...args),
      run: async () => ({ meta: sql.prepare(statement).run(...args) }),
    };
  } };
} } };

async function call(path, headers = {}, body, method = body === undefined ? "GET" : "POST") {
  const response = await relay.fetch(new Request("https://relay.example" + path, {
    method, headers: { "Content-Type": "application/json", ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
  return { status: response.status, body: await response.json() };
}

async function pair() {
  const verifier = randomBytes(32).toString("base64url");
  const challenge = createHash("sha256").update(verifier).digest("base64url");
  assert.equal((await call("/device/exchange", {}, { verifier })).status, 401);
  assert.equal((await call("/site/approve", owner, { challenge })).status, 200);
  const requests = await Promise.all([
    call("/device/exchange", {}, { verifier }),
    call("/device/exchange", {}, { verifier }),
  ]);
  assert.deepEqual(requests.map(result => result.status).sort(), [200, 401]);
  const { token } = requests.find(result => result.status === 200).body;
  return { Authorization: "Bearer " + token };
}

try {
  for (const migration of ["0000_sync.sql", "0001_devices.sql"]) {
    sql.exec(readFileSync(new URL("./drizzle/" + migration, import.meta.url), "utf8"));
  }
  assert.equal((await call("/site/portfolio", { "X-Blink-Site-Subject": "owner" })).status, 401);
  assert.equal((await call("/device/portfolio")).status, 401);
  const device = await pair();
  assert.equal((await call("/site/fixture", owner, {})).body.revision, 1);
  assert.equal((await call("/device/portfolio", device)).body.transactions[0].reference, "synthetic-chatgpt");
  assert.equal((await call("/device/fixture", device, {})).body.revision, 2);
  assert.equal((await call("/site/portfolio", owner)).body.transactions[1].reference, "synthetic-android");
  const other = { ...owner, "X-Blink-Site-Subject": "another-owner" };
  assert.equal((await call("/site/portfolio", other)).body.revision, 0);
  sql.close();
  sql = new DatabaseSync(database);
  assert.equal((await call("/device/portfolio", device)).body.revision, 2);
  assert.equal((await call("/device/revoke", device, {})).status, 200);
  assert.equal((await call("/device/portfolio", device)).status, 401);
  const next = await pair();
  sql.exec("UPDATE devices SET token_expires = 0 WHERE revoked = 0");
  assert.equal((await call("/device/portfolio", next)).status, 401);
  const final = await pair();
  assert.equal((await call("/site/revoke", owner, {})).status, 200);
  assert.equal((await call("/device/portfolio", final)).status, 401);
  console.log("Relay contract passed: approval, single-use exchange, round trip, isolation, expiry, revocation and database reopen");
} finally {
  sql.close();
  rmSync(directory, { recursive: true, force: true });
}
