// Run with: node --test supabase/functions/join/join.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { join, type Joining } from "./handler.ts";

const good = { email: "a@b.test", password: "long enough", name: "A", adult: true };
const post = (body: unknown) => new Request("https://x.test", { method: "POST", body: JSON.stringify(body) });

function server(made: Awaited<ReturnType<Joining["create"]>> = "done") {
  const log: string[] = [];
  const s: Joining = { create: async (email) => (log.push(`create ${email}`), made) };
  return { s, log };
}

test("anybody gets an account without a code", async () => {
  const { s, log } = server();
  assert.equal((await join(post(good), s)).status, 201);
  assert.deepEqual(log, ["create a@b.test"]);
});

test("an older app's code is not looked at", async () => {
  const { s } = server();
  assert.equal((await join(post({ ...good, invite: "anything" }), s)).status, 201);
});

test("an account that cannot be made says why", async () => {
  for (const [made, status] of [["taken", 409], ["weak", 400], ["failed", 502]] as const) {
    const { s } = server(made);
    assert.equal((await join(post(good), s)).status, status);
  }
});

test("incomplete or under-age requests make no account", async () => {
  for (const wrong of [null, {}, { ...good, email: "a" }, { ...good, password: "short" }, { ...good, adult: false }]) {
    const { s, log } = server();
    assert.equal((await join(post(wrong), s)).status, 400);
    assert.equal(log.length, 0);
  }
});
