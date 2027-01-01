// Run with: node --test supabase/functions/transcribe/transcribe.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { secondsOf } from "./m4a.ts";
import { BAD_KEY } from "../_shared/key.ts";
import { handle, type Job, MODEL, type Server, wordsOf } from "./handler.ts";

function box(name: string, ...inside: Uint8Array[]) {
  const size = 8 + inside.reduce((n, i) => n + i.length, 0);
  const all = new Uint8Array(size);
  new DataView(all.buffer).setUint32(0, size);
  all.set(new TextEncoder().encode(name), 4);
  let at = 8;
  for (const i of inside) {
    all.set(i, at);
    at += i.length;
  }
  return all;
}

/** An m4a file as Android writes them, with the description after the sound. */
function sound(seconds: number, bytes = 100, version = 0) {
  const head = new Uint8Array(version ? 36 : 24);
  const view = new DataView(head.buffer);
  head[0] = version;
  view.setUint32(version ? 20 : 12, 44100);
  if (version) view.setBigUint64(24, BigInt(Math.round(seconds * 44100)));
  else view.setUint32(16, Math.round(seconds * 44100));
  return new Uint8Array([
    ...box("ftyp", new TextEncoder().encode("mp42....")),
    ...box("mdat", new Uint8Array(bytes)),
    ...box("moov", box("mvhd", new Uint8Array(100)), box("trak", box("tkhd", new Uint8Array(84)), box("mdia", box("mdhd", head)))),
  ]);
}

const said = {
  status: "completed",
  steps: [{ content: [{ text: "Szia world", annotations: [
    { type: "word_info", text: "Szia", end_offset: "0.400s" },
    { type: "word_info", text: "world", start_offset: "1.5s", end_offset: "2s" },
  ] }] }],
};

function server(answers: Record<string, unknown> = {}, more: Partial<Server> = {}) {
  const calls: { method: string; url: string; init: RequestInit }[] = [];
  const jobs = new Map<string, Job>();
  const count = { taken: 0, givenBack: 0 };
  const s: Server = {
    key: "test-key",
    userOf: async () => "otto",
    take: async (_, n) => ((count.taken += n), true),
    giveBack: async (_, n) => void (count.givenBack += n),
    keepJob: async (id, job) => void jobs.set(id, job),
    job: async (id) => jobs.get(id) ?? null,
    dropJob: async (id) => jobs.delete(id),
    fetch: (async (url: string, init: RequestInit = {}) => {
      const method = init.method ?? "GET";
      calls.push({ method, url, init });
      if (method === "DELETE") return new Response("{}");
      if (url.endsWith("/upload/v1beta/files")) return new Response("{}", { headers: { "x-goog-upload-url": "https://up.test/1" } });
      if (url === "https://up.test/1") return Response.json({ file: { name: "files/f1", uri: "https://generativelanguage.googleapis.com/v1beta/files/f1", state: "ACTIVE" } });
      const answer = answers[method] ?? { id: "interactions/job1", status: "in_progress" };
      return answer instanceof Response ? answer : Response.json(answer);
    }) as typeof fetch,
    ...more,
  };
  return { s, calls, jobs, count };
}

const post = (body: BodyInit = sound(2.3)) => new Request("https://x.test", { method: "POST", body });
const get = (id: string) => new Request(`https://x.test?id=${id}`);

test("the length is read from the file", () => {
  assert.equal(secondsOf(sound(10.5)), 10.5);
  assert.equal(secondsOf(sound(10.5, 100, 1)), 10.5);
  assert.equal(secondsOf(sound(1, 1_200_000))! > 99, true, "a large file cannot pass for a second");
  const whole = sound(10);
  for (const bad of [new Uint8Array(0), new Uint8Array(50), whole.slice(0, whole.length - 30), whole.slice(0, 60), sound(0), new TextEncoder().encode("not a recording at all")]) assert.equal(secondsOf(bad), null);
});

test("a recording is uploaded and started, and its words come with the second call", async () => {
  const { s, calls, jobs, count } = server({ GET: said });
  const started = await handle(post(), s);
  assert.equal(started.status, 202);
  assert.deepEqual(await started.json(), { id: "job1" });
  const body = JSON.parse(calls[2].init.body as string);
  assert.equal(body.model, MODEL);
  assert.equal(body.background, true);
  assert.equal(body.input[0].mime_type, "audio/m4a");
  assert.equal(body.input[0].uri, "https://generativelanguage.googleapis.com/v1beta/files/f1");
  assert.ok(calls.every((c) => !c.url.includes("test-key") && new Headers(c.init.headers).get("x-goog-api-key") === "test-key"));

  const done = await handle(get("job1"), s);
  assert.deepEqual(await done.json(), { words: [[0, 400, "Szia"], [1500, 2000, "world"]] });
  assert.deepEqual(count, { taken: 3, givenBack: 0 });
  assert.equal(jobs.size, 0);
  assert.deepEqual(calls.filter((c) => c.method === "DELETE").map((c) => c.url.split("/v1beta/")[1]), ["interactions/job1", "files/f1"]);
});

test("nobody can fetch another person's text", async () => {
  const { s, jobs, calls } = server({ GET: said });
  jobs.set("job1", { user: "someone else", seconds: 3, file: "files/f1" });
  for (const id of ["job1", "unknown", "../files/f1", ""]) assert.equal((await handle(get(id), s)).status, 410);
  assert.equal(calls.length, 0);
  assert.equal((await handle(get("job1"), { ...s, userOf: async () => null })).status, 401);
});

test("while Google works, or can't be reached for a moment, the app is told to wait", async () => {
  for (const GET of [{ status: "in_progress" }, new Response("", { status: 500 })]) {
    const { s, jobs, count } = server({ GET });
    jobs.set("job1", { user: "otto", seconds: 3, file: "files/f1" });
    assert.equal((await handle(get("job1"), s)).status, 202);
    assert.equal(jobs.size, 1);
    assert.equal(count.givenBack, 0);
  }
});

test("minutes are given back once when nothing comes of it", async () => {
  const errors = console.error;
  console.error = () => {};
  const refused = server({ POST: new Response("quota", { status: 429 }) });
  assert.equal((await handle(post(), refused.s)).status, 503);
  assert.deepEqual(refused.count, { taken: 3, givenBack: 3 });

  const failed = server({ GET: { status: "failed", errors: ["RESOURCE_EXHAUSTED"] } });
  failed.jobs.set("job1", { user: "otto", seconds: 3, file: "files/f1" });
  assert.equal((await handle(get("job1"), failed.s)).status, 503);
  assert.equal((await handle(get("job1"), failed.s)).status, 410);
  assert.equal(failed.count.givenBack, 3);
  console.error = errors;
});

test("what is not a recording, or no longer fits the month, never reaches Google", async () => {
  const { s, calls, count } = server();
  assert.equal((await handle(post("hello there"), s)).status, 400);
  assert.equal((await handle(post(sound(1000)), s)).status, 413);
  assert.equal(count.taken, 0);
  assert.equal((await handle(post(), { ...s, take: async () => false })).status, 429);
  assert.equal(calls.length, 0);
});

test("silence gives no words, but text without times is not passed off as silence", () => {
  assert.deepEqual(wordsOf({ steps: [] }), []);
  assert.equal(wordsOf({ steps: [{ content: [{ text: "Hello" }] }] }), null);
});

test("a person's own key does all of it, and is named when Google refuses it", async () => {
  const own = "AQ.own-key-of-somebody_1234567890";
  const mine = (r: Request) => (r.headers.set("x-gemini-key", own), r);
  const good = server({ GET: said }, { key: undefined });
  assert.equal((await handle(mine(post()), good.s)).status, 202);
  assert.equal((await handle(mine(get("job1")), good.s)).status, 200);
  assert.ok(good.calls.every((c) => new Headers(c.init.headers).get("x-goog-api-key") === own));

  const usual = console.error;
  const log: unknown[] = [];
  console.error = (...line: unknown[]) => void log.push(...line);
  const refusal = () => new Response(`API key ${own} is not valid`, { status: 401 });
  const bad = server({ POST: refusal(), GET: refusal() });
  const started = await handle(mine(post()), bad.s);
  bad.jobs.set("job1", { user: "otto", seconds: 3, file: "files/f1" });
  const fetched = await handle(mine(get("job1")), bad.s);
  console.error = usual;
  for (const r of [started, fetched]) assert.deepEqual([r.status, (await r.json()).message], [403, BAD_KEY]);
  assert.deepEqual(bad.count, { taken: 0, givenBack: 3 });
  assert.equal(bad.jobs.size, 0);
  assert.ok(log.length > 0 && !log.join().includes(own));
});

test("the app is told when a key of one's own would get past the refusal", async () => {
  const month = await handle(post(), server({}, { take: async () => false }).s);
  assert.deepEqual([month.status, (await month.json()).ownKey], [429, true]);
  const usual = console.error;
  console.error = () => {};
  const out = await handle(post(), server({ POST: new Response("{}", { status: 429 }) }).s);
  const busy = await handle(post(), server({ POST: new Response("{}", { status: 503 }) }).s);
  console.error = usual;
  assert.deepEqual([out.status, (await out.json()).ownKey], [503, true]);
  assert.equal((await busy.json()).ownKey, undefined);
});
