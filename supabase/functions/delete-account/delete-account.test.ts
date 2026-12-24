// Run with: node --test supabase/functions/delete-account/delete-account.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { handle, type Server } from "./handler.ts";

const post = () => new Request("https://x.test", { method: "POST" });

function server(files: string[], more: Partial<Server> = {}) {
  const log: string[] = [];
  const s: Server = {
    userOf: async () => "jo",
    filesOf: async () => files.slice(0, 2),
    removeFiles: async (names) => {
      log.push(...names);
      files.splice(0, names.length);
    },
    removeUser: async (id) => void log.push(`user ${id}`),
    ...more,
  };
  return { s, log };
}

test("every file goes, then the person", async () => {
  const { s, log } = server(["a", "b", "c"]);
  assert.equal((await handle(post(), s)).status, 200);
  assert.deepEqual(log, ["a", "b", "c", "user jo"]);
});

test("nothing is deleted without a valid sign-in or by opening a link", async () => {
  const { s, log } = server(["a"], { userOf: async () => null });
  assert.equal((await handle(post(), s)).status, 401);
  assert.equal((await handle(new Request("https://x.test"), server(["a"]).s)).status, 405);
  assert.deepEqual(log, []);
});

test("the person stays when files could not be removed, so it can be tried again", async () => {
  const { s, log } = server(["a"], { removeFiles: async () => { throw new Error("storage is down"); } });
  assert.equal((await handle(post(), s)).status, 500);
  assert.deepEqual(log, []);
});
