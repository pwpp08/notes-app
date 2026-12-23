// Run with: node --test supabase/functions/ask/ask.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { ACTIONS, buildRequest, FLASH, LITE, readAsk, RECIPES } from "./gemini.ts";
import { handle, type Server } from "./handler.ts";

const image = { mimeType: "image/png", data: "aGk=" };
const post = (body: unknown) => new Request("https://x.test", { method: "POST", body: JSON.stringify(body) });

function server(statuses: number[], more: Partial<Server> = {}) {
  const calls: { url: string; init: RequestInit }[] = [];
  const s: Server = {
    key: "test-key",
    userOf: async () => "user",
    takeOne: async () => true,
    fetch: (async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return new Response("data: {}\n\n", { status: statuses[calls.length - 1] });
    }) as typeof fetch,
    ...more,
  };
  return { s, calls };
}

test("Flash is never asked for minimal thinking, which it rejects", () => {
  for (const a of ACTIONS) if (RECIPES[a].model === FLASH) assert.notEqual(RECIPES[a].thinking, "minimal");
});

test("the circled image is sent, with search only for find and a schema only for cards", () => {
  const next = buildRequest({ action: "next", image });
  assert.deepEqual(next.contents[0].parts[0], { inlineData: image });
  assert.ok(!("tools" in next) && !("responseSchema" in next.generationConfig));
  assert.ok("tools" in buildRequest({ action: "find", image }));
  assert.ok("responseSchema" in buildRequest({ action: "cards", image }).generationConfig);
});

test("bad requests are refused before they cost a question", async () => {
  for (const body of [null, {}, { action: "delete" }, { action: "next" }, { action: "chat", image }, { action: "next", image: { mimeType: "text/html", data: "" } }]) {
    assert.equal(typeof readAsk(body), "string");
  }
  const { s, calls } = server([200], { takeOne: async () => assert.fail("counted") });
  assert.equal((await handle(post({ action: "next" }), s)).status, 400);
  assert.equal(calls.length, 0);
});

test("answers stream through, and the key goes in a header, not the address", async () => {
  const { s, calls } = server([200]);
  const r = await handle(post({ action: "explain", image }), s);
  assert.equal(r.headers.get("x-model"), FLASH);
  assert.equal(await r.text(), "data: {}\n\n");
  assert.ok(!calls[0].url.includes("test-key"));
  assert.equal(new Headers(calls[0].init.headers).get("x-goog-api-key"), "test-key");
});

test("Flash-Lite steps in when Flash is over its limit", async () => {
  const { s } = server([429, 200]);
  assert.equal((await handle(post({ action: "check", image }), s)).headers.get("x-model"), LITE);
  assert.equal((await handle(post({ action: "check", image }), server([429, 503]).s)).status, 503);
  const refused = server([400, 200]);
  assert.equal((await handle(post({ action: "check", image }), refused.s)).status, 502);
  assert.equal(refused.calls.length, 1);
});

test("no sign-in, no questions left and no key each stop the call", async () => {
  const ask = { action: "next", image };
  for (const [more, status] of [[{ userOf: async () => null }, 401], [{ takeOne: async () => false }, 429], [{ key: undefined }, 500]] as const) {
    const { s, calls } = server([200], more);
    assert.equal((await handle(post(ask), s)).status, status);
    assert.equal(calls.length, 0);
  }
});
