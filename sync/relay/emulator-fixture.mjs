import { createServer } from "node:http";
import { readFileSync, readdirSync } from "node:fs";
import { randomBytes } from "node:crypto";
import { DatabaseSync } from "node:sqlite";
import relay from "./worker.mjs";
import site from "../sites/index.mjs";

const db = new DatabaseSync(":memory:");
const migrations = new URL("./drizzle/", import.meta.url);
for (const migration of readdirSync(migrations).sort()) db.exec(readFileSync(new URL(migration, migrations), "utf8"));
const env = {
  BLINK_PORTFOLIO_ENABLED: "true",
  BLINK_RELAY_ORIGIN: "https://test-relay.invalid",
  BLINK_SITE_KEY: randomBytes(32).toString("base64url"),
  DB: { prepare(sql) {
    return { bind(...args) {
      return {
        first: async () => db.prepare(sql).get(...args),
        all: async () => ({ results: db.prepare(sql).all(...args) }),
        run: async () => ({ meta: db.prepare(sql).run(...args) }),
      };
    } };
  } },
};
globalThis.fetch = (url, options) => relay.fetch(new Request(url, options), env);
const subjectHeaders = { "oai-authenticated-user-id": "emulator-fixture-owner" };
const siteOrigin = "https://test-site.invalid";

async function approve(path) {
  const markup = await (await site.fetch(new Request(siteOrigin + path, { headers: subjectHeaders }), env)).text();
  const expires = markup.match(/name="expires" value="([^"]+)"/)?.[1];
  const proof = markup.match(/name="proof" value="([^"]+)"/)?.[1];
  if (!expires || !proof) return Response.json({ error: "Fixture approval form unavailable" }, { status: 400 });
  return site.fetch(new Request(siteOrigin + path, {
    method: "POST", headers: subjectHeaders, body: new URLSearchParams({ expires, proof }),
  }), env);
}

async function tool(name, args) {
  const response = await site.fetch(new Request(siteOrigin + "/mcp", {
    method: "POST", headers: subjectHeaders,
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name, arguments: args } }),
  }), env);
  const result = await response.json();
  if (!result.result || result.result.isError) return Response.json({ error: "Fixture MCP call failed" }, { status: 400 });
  return Response.json(JSON.parse(result.result.content[0].text));
}

async function route(path, method, headers, body) {
  if (path === "/health") return Response.json({ ready: true });
  if (path.startsWith("/device/v2/")) {
    return relay.fetch(new Request("https://test-relay.invalid" + path, { method, headers, body }), env);
  }
  if (method !== "POST") return Response.json({ error: "Not found" }, { status: 404 });
  const input = JSON.parse(body.toString());
  if (path === "/fixture/link") return approve("/link?challenge=" + encodeURIComponent(input.challenge));
  if (path === "/fixture/review") return approve("/review?id=" + encodeURIComponent(input.id));
  if (path === "/fixture/tool") return tool(input.name, input.args);
  return Response.json({ error: "Not found" }, { status: 404 });
}

createServer(async (incoming, outgoing) => {
  try {
    const chunks = [];
    let size = 0;
    for await (const bytes of incoming) {
      size += bytes.length;
      if (size > 196608) throw new Error("Fixture request too large");
      chunks.push(bytes);
    }
    const body = chunks.length ? Buffer.concat(chunks) : undefined;
    const response = await route(incoming.url, incoming.method, incoming.headers, body);
    outgoing.writeHead(response.status, Object.fromEntries(response.headers));
    outgoing.end(Buffer.from(await response.arrayBuffer()));
  } catch {
    outgoing.writeHead(500);
    outgoing.end("Fixture error");
  }
}).listen(8787, "127.0.0.1");
