// Run with: node --test supabase/functions/join/join.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { join, type Joining } from "./handler.ts";

const good = { email: "a@b.test", password: "long enough", name: "A", invite: "abcd-2345", adult: true };
const post = (body: unknown) => new Request("https://x.test", { method: "POST", body: JSON.stringify(body) });

function server(made: Awaited<ReturnType<Joining["create"]>> = "done") {
  const log: string[] = [];
  const s: Joining = {
    useInvite: async (code) => (log.push(`use ${code}`), code === "ABCD2345"),
    giveBackInvite: async (code) => void log.push(`back ${code}`),
    create: async (email) => (log.push(`create ${email}`), made),
  };
  return { s, log };
}

test("a friend with a code gets an account", async () => {
  const { s, log } = server();
  assert.equal((await join(post(good), s)).status, 201);
  assert.deepEqual(log, ["use ABCD2345", "create a@b.test"]);
});

test("a wrong code makes no account", async () => {
  const { s, log } = server();
  assert.equal((await join(post({ ...good, invite: "guess" }), s)).status, 403);
  assert.deepEqual(log, ["use GUESS"]);
});

test("a failed account does not cost the code", async () => {
  for (const [made, status] of [["taken", 409], ["weak", 400], ["failed", 502]] as const) {
    const { s, log } = server(made);
    assert.equal((await join(post(good), s)).status, status);
    assert.equal(log.at(-1), "back ABCD2345");
  }
});

test("incomplete or under-age requests never reach the code", async () => {
  for (const wrong of [null, {}, { ...good, email: "a" }, { ...good, password: "short" }, { ...good, adult: false }, { ...good, invite: 5 }]) {
    const { s, log } = server();
    assert.equal((await join(post(wrong), s)).status, 400);
    assert.equal(log.length, 0);
  }
});
