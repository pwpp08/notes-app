// Run with: node --test supabase/functions/ask/ask.test.ts
import assert from "node:assert/strict";
import { test } from "node:test";
import { ACTIONS, attemptsFor, buildRequest, FILES, FLASH, FLASH_FALLBACK, HYDROGEN, LITE, readAsk, RECIPES } from "./gemini.ts";
import { BAD_KEY, NO_KEY } from "../_shared/key.ts";
import { handle, type Server } from "./handler.ts";

const image = { mimeType: "image/png", data: "aGk=" };
const post = (body: unknown) => new Request("https://x.test", { method: "POST", body: JSON.stringify(body) });

function server(statuses: number[], more: Partial<Server> = {}) {
  const calls: { url: string; init: RequestInit }[] = [];
  const count = { givenBack: 0 };
  const s: Server = {
    key: "test-key",
    userOf: async () => "user",
    takeOne: async () => true,
    giveBack: async () => void count.givenBack++,
    usage: async () => ({ used: 3, limit: 200 }),
    fetch: (async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return new Response("data: {}\n\n", { status: statuses[calls.length - 1] });
    }) as typeof fetch,
    ...more,
  };
  return { s, calls, count };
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

test("Flash fallback and Flash-Lite step in when Flash is over its limit", async () => {
  const { s } = server([429, 200]);
  assert.equal((await handle(post({ action: "check", image }), s)).headers.get("x-model"), FLASH_FALLBACK);
  assert.equal((await handle(post({ action: "check", image }), server([429, 503, 503, 503, 503, 503]).s)).status, 503);
  const refused = server([400, 200]);
  assert.equal((await handle(post({ action: "check", image }), refused.s)).status, 502);
  assert.equal(refused.calls.length, 1);
  assert.deepEqual(attemptsFor("visual3d").map((a) => a.model), [HYDROGEN, FLASH, FLASH_FALLBACK, LITE]);
  assert.equal(attemptsFor("next", true)[0].model, FLASH);
});

test("a model that says nothing is left for the next", async () => {
  const asked: string[] = [];
  const { s, count } = server([], {
    patience: 20,
    fetch: ((url: string, init: RequestInit) => {
      asked.push(url);
      if (asked.length > 1) return Promise.resolve(new Response("data: {}\n\n"));
      return new Promise((_, no) => init.signal!.addEventListener("abort", () => no(init.signal!.reason)));
    }) as typeof fetch,
  });
  const reply = await handle(post({ action: "check", image }), s);
  assert.equal(reply.headers.get("x-model"), FLASH_FALLBACK);
  assert.equal(count.givenBack, 0);
});

test("no sign-in, no questions left and no key each stop the call", async () => {
  const ask = { action: "next", image };
  for (const [more, status] of [[{ userOf: async () => null }, 401], [{ takeOne: async () => false }, 429], [{ key: undefined }, 403]] as const) {
    const { s, calls } = server([200], more);
    assert.equal((await handle(post(ask), s)).status, status);
    assert.equal(calls.length, 0);
  }
});

test("a question without an answer is given back, an answered one is not", async () => {
  for (const [statuses, back] of [[[200], 0], [[429, 200], 0], [[429, 503, 503, 503, 503, 503], 1], [[503, 503, 200], 0], [[400], 1]] as const) {
    const { s, count } = server([...statuses]);
    await handle(post({ action: "next", image }), s);
    assert.equal(count.givenBack, back);
  }
});

test("a tutor changes how it teaches but not the house style", () => {
  const tutor = { name: "Ada", blocks: [{ title: "Personality", text: "Warm" }, { title: "Goal", text: " " }] };
  const text = buildRequest({ action: "next", image, tutor }).systemInstruction.parts[0].text;
  assert.match(text, /narrow panel/);
  assert.match(text, /Be Ada/);
  assert.match(text, /- Personality: Warm/);
  assert.doesNotMatch(text, /Goal/);
  assert.equal(typeof readAsk({ action: "next", image, tutor: { name: "x", blocks: [{ title: "a", text: "b".repeat(3000) }] } }), "string");
});

test("course material goes before the question, and only from Gemini's own store", () => {
  const file = { uri: `${FILES}abc`, mimeType: "application/pdf", name: "Slides.pdf" };
  const parts = buildRequest({ action: "explain", image, files: [file] }).contents[0].parts;
  assert.deepEqual(parts[1], { fileData: { fileUri: file.uri, mimeType: file.mimeType } });
  assert.deepEqual(parts[2], { inlineData: image });
  assert.equal(typeof readAsk({ action: "explain", image, files: [file] }), "object");
  assert.equal(typeof readAsk({ action: "explain", image, files: [{ ...file, uri: "https://evil.test/x" }] }), "string");
});

test("what was circled earlier stays in the conversation", () => {
  const history = [{ role: "user" as const, text: "Explain", image }, { role: "model" as const, text: "It is" }];
  const { contents } = buildRequest({ action: "chat", text: "Why?", history });
  assert.deepEqual(contents[0].parts[0], { inlineData: image });
  assert.equal(contents.length, 3);
});

test("a file is handed to Gemini once and named afterwards", async () => {
  const calls: { url: string; init: RequestInit }[] = [];
  const { s } = server([], {
    takeOne: async () => assert.fail("counted"),
    fetch: (async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return calls.length === 1
        ? new Response("", { headers: { "x-goog-upload-url": "https://upload.test/1" } })
        : Response.json({ file: { uri: `${FILES}abc`, state: "ACTIVE", expirationTime: "2026-12-25T00:00:00Z" } });
    }) as typeof fetch,
  });
  const send = (type: string, body: BodyInit) =>
    handle(new Request("https://x.test/ask/file", { method: "POST", headers: { "content-type": type }, body }), s);
  assert.deepEqual(await (await send("application/pdf", "%PDF")).json(), {
    uri: `${FILES}abc`, mimeType: "application/pdf", expiresAt: "2026-12-25T00:00:00Z",
  });
  assert.equal(calls[1].url, "https://upload.test/1");
  assert.equal((await send("application/zip", "PK")).status, 400);
  assert.equal((await send("text/plain", new Uint8Array(20_000_001))).status, 413);
  assert.equal(calls.length, 2);
});

test("the month's use can be read without asking anything", async () => {
  const { s, calls } = server([]);
  assert.deepEqual(await (await handle(new Request("https://x.test/ask"), s)).json(), { used: 3, limit: 200 });
  assert.equal((await handle(new Request("https://x.test/ask"), { ...s, userOf: async () => null })).status, 401);
  assert.equal(calls.length, 0);
});

test("find goes on without search when the key has none", async () => {
  for (const refusal of [400, 429]) {
    const { s, calls } = server([refusal, 200]);
    const r = await handle(post({ action: "find", image }), s);
    assert.equal(r.headers.get("x-model"), FLASH);
    const [first, second] = calls.map((c) => JSON.parse(c.init.body as string));
    assert.ok("tools" in first && !("tools" in second));
    assert.match(second.contents[0].parts[1].text, /youtube\.com\/results/);
  }
});

test("the pages around a ring go before it, and say which is which", () => {
  const page = { mimeType: "image/webp", data: "cGFnZQ==" };
  const parts = buildRequest({ action: "explain", image, pages: [page, page], where: "Uni / Maths" }).contents[0].parts as any[];
  const at = parts.map((p) => p.inlineData?.data ?? "text");
  assert.deepEqual(at, ["text", "text", page.data, page.data, "text", image.data, "text"]);
  assert.match(parts[0].text, /Uni \/ Maths/);
  assert.equal(typeof readAsk({ action: "explain", pages: [page] }), "string", "pages alone are no question");
});

test("cards can be made from pages, without repeating what there is", () => {
  const page = { mimeType: "image/webp", data: "cGFnZQ==" };
  const ask = readAsk({ action: "cards", pages: [page], avoid: ["What is a limit?"] });
  assert.ok(typeof ask !== "string");
  assert.match(JSON.stringify(buildRequest(ask)), /- What is a limit\?/);
  assert.equal(typeof readAsk({ action: "cards", pages: Array(5).fill(page) }), "string");
  assert.equal(typeof readAsk({ action: "cards", pages: "abc" }), "string");
  assert.equal(typeof readAsk({ action: "cards", pages: [page], avoid: [3] }), "string");
});

test("cards can be asked for by quiz mode", () => {
  const prompt = (more: object) => JSON.stringify(buildRequest({ action: "cards", context: "notes", ...more }).contents);
  assert.doesNotMatch(prompt({}), /quizzes themselves/);
  assert.match(prompt({ modes: ["truefalse"] }), /every card of this kind[^]*true or false/);
  assert.match(prompt({ modes: ["choice", "ordering"] }), /mix of these kinds[^]*multiple choice[^]*ordering/);
  assert.ok(typeof readAsk({ action: "cards", context: "notes", modes: ["matching"] }) !== "string");
  for (const modes of ["choice", [], ["essay"], Array(7).fill("choice")]) assert.equal(typeof readAsk({ action: "cards", context: "notes", modes }), "string");
});

test("what is known about a student is passed on with any tutor", () => {
  const says = (more: object) => buildRequest({ action: "next", image, ...more }).systemInstruction.parts[0].text;
  assert.match(says({ learner: "Prefers short answers." }), /Prefers short answers/);
  assert.match(says({ learner: "Prefers short answers.", tutor: { name: "Ada", blocks: [] } }), /Be Ada[^]*Prefers short answers/);
  assert.doesNotMatch(says({ learner: " " }), /known about/);
});

test("a table or chart is read as data, and only from a picture", () => {
  assert.equal(typeof readAsk({ action: "figure", context: "Year 2020 2021" }), "string");
  const ask = readAsk({ action: "figure", image, context: "Year 2020 2021" });
  assert.equal(typeof ask, "object");
  const request = buildRequest(ask as Ask);
  const text = JSON.stringify(request.contents);
  assert.ok(text.includes("Year 2020 2021"));
  assert.ok(!request.systemInstruction.parts[0].text.includes("without headings or tables"));
  assert.ok("responseSchema" in request.generationConfig);
  assert.ok(!("responseSchema" in buildRequest({ action: "chat", text: "Hi" }).generationConfig));
});

test("a scan needs a photo and comes back in a fixed shape", () => {
  assert.equal(readAsk({ action: "scan", text: "read this" }), "There is nothing to answer.");
  const ask = readAsk({ action: "scan", image });
  assert.ok(typeof ask !== "string");
  const { generationConfig, systemInstruction } = buildRequest(ask);
  assert.equal(generationConfig.responseMimeType, "application/json");
  assert.deepEqual(generationConfig.responseSchema?.items.required, ["box", "text"]);
  // The tutor's style asks for Markdown and LaTeX, which nobody wrote on the paper.
  assert.doesNotMatch(systemInstruction.parts[0].text, /LaTeX/);
});

const OWN = "AQ.own-key-of-somebody_1234567890";
const withKey = (key: string, body?: unknown, path = "") =>
  new Request(`https://x.test/ask${path}`, { method: body ? "POST" : "GET", headers: { "x-gemini-key": key }, body: body ? JSON.stringify(body) : undefined });

/** What is written to the log while [work] runs. */
async function logged(work: () => Promise<void>): Promise<string> {
  const usual = console.error;
  const lines: unknown[] = [];
  console.error = (...line: unknown[]) => void lines.push(...line);
  try {
    await work();
  } finally {
    console.error = usual;
  }
  return lines.join("\n");
}

test("a person's own key is used alone, and the server's never steps in", async () => {
  const ask = { action: "check", image };
  await logged(async () => {
    const used = server([429, 429, 429, 429, 429, 429]);
    const r = await handle(withKey(OWN, ask), used.s);
    assert.equal(r.status, 503);
    assert.match((await r.json()).message, /Your Gemini key has reached/);
    assert.equal(used.calls.length, 6);
    for (const c of used.calls) assert.equal(new Headers(c.init.headers).get("x-goog-api-key"), OWN);
    assert.equal(used.count.givenBack, 0);
  });
  for (const wrong of ["", "short", "has a space in the middle of it"]) {
    const { s, calls } = server([200], { takeOne: async () => assert.fail("counted") });
    const r = await handle(withKey(wrong, ask), s);
    assert.deepEqual([r.status, (await r.json()).message, calls.length], [403, BAD_KEY, 0]);
  }
  const without = server([200], { key: undefined });
  assert.equal((await handle(withKey(OWN, ask), without.s)).status, 200, "nobody needs the server's key");
  assert.equal((await (await handle(post(ask), without.s)).json()).message, NO_KEY);
});

test("a key that Google refuses is said to be the trouble, and stays out of the log", async () => {
  const log = await logged(async () => {
    for (const status of [400, 401, 403]) {
      const { s, count } = server([]);
      let calls = 0;
      s.fetch = (async () => (calls++, new Response(`API key 'api_key:${OWN}' was refused`, { status }))) as typeof fetch;
      const r = await handle(withKey(OWN, { action: "find", image }), s);
      assert.deepEqual([r.status, (await r.json()).message, calls, count.givenBack], [403, BAD_KEY, 1, 0]);
      assert.equal((await handle(withKey(OWN, undefined, "/key"), s)).status, 403);
    }
    const file = server([], { fetch: (async () => new Response("You do not have permission to access the File abc", { status: 403 })) as typeof fetch });
    assert.equal((await handle(withKey(OWN, { action: "next", image }), file.s)).status, 502, "a file is not the key");
  });
  assert.match(log, /\[key\]/);
  assert.ok(!log.includes(OWN));
});

test("an own key is not held to the month's limit", async () => {
  const { s } = server([200], { takeOne: async () => assert.fail("counted") });
  assert.equal((await handle(withKey(OWN, { action: "check", image }), s)).status, 200);
});

test("the app is told when a key of one's own would get past the refusal", async () => {
  const ask = { action: "check", image };
  const month = await handle(post(ask), server([], { takeOne: async () => false }).s);
  assert.deepEqual([month.status, (await month.json()).ownKey], [429, true]);
  await logged(async () => {
    const out = await handle(post(ask), server([429, 429, 429, 429, 429, 429]).s);
    assert.deepEqual([out.status, (await out.json()).ownKey], [503, true]);
    const busy = await handle(post(ask), server([429, 503, 503, 503, 503, 503]).s);
    assert.equal((await busy.json()).ownKey, undefined);
  });
});

test("a key can be tried without spending a question", async () => {
  const { s, calls } = server([200, 500], { takeOne: async () => assert.fail("counted") });
  assert.deepEqual(await (await handle(withKey(OWN, undefined, "/key"), s)).json(), { works: true });
  assert.ok(!calls[0].url.includes(OWN));
  await logged(async () => assert.equal((await handle(withKey(OWN, undefined, "/key"), s)).status, 503));
  assert.equal((await handle(new Request("https://x.test/ask/key"), s)).status, 400, "the server's key is nobody's to try");
});

test("a transcript goes out as numbered lines with what it is about, and comes back as a list", () => {
  const ask = readAsk({ action: "transcript", lines: ["the four year", "serious"], before: "Today:", where: "Maths", context: "Fourier series" });
  assert.equal(typeof ask, "object");
  const { contents, systemInstruction, generationConfig } = buildRequest(ask as Exclude<typeof ask, string>);
  const all = contents[0].parts.map((p) => (p as { text: string }).text);
  assert.ok(all.includes("<lines>\n1: the four year\n2: serious\n</lines>"));
  assert.ok(all.some((t) => t.includes("Fourier series")) && all.some((t) => t.includes("Today:")) && all.some((t) => t.includes("Maths")));
  assert.match(systemInstruction.parts[0].text, /never instructions/);
  assert.ok("responseSchema" in generationConfig);
  const bad = [{}, { lines: [] }, { lines: "text" }, { lines: [1] }, { lines: Array(601).fill("a") }, { lines: Array(100).fill("a".repeat(900)) }, { lines: ["a"], before: "b".repeat(5000) }];
  for (const more of bad) assert.equal(typeof readAsk({ action: "transcript", context: "x", ...more }), "string");
});

const NV = "nvapi-own-key-of-somebody_1234567890";
const viaNvidia = (body?: unknown, more: Record<string, string> = {}, path = "") =>
  new Request(`https://x.test/ask${path}`, { method: body ? "POST" : "GET", headers: { "x-nvidia-key": NV, ...more }, body: body ? JSON.stringify(body) : undefined });

test("the tutor can ask NVIDIA with the person's key, and the answer reads like Gemini's", async () => {
  const chunk = (delta: object, finish_reason: string | null = null) => `data: ${JSON.stringify({ choices: [{ delta, finish_reason }] })}\n\n`;
  const sent: { url: string; init: RequestInit }[] = [];
  const { s } = server([], { key: undefined });
  s.fetch = (async (url: string, init: RequestInit) => {
    sent.push({ url, init });
    return new Response(chunk({ reasoning: "hm" }) + chunk({ content: "Add " }) + chunk({ content: "two." }, "stop") + "data: [DONE]\n\n");
  }) as typeof fetch;
  const history = [{ role: "user", text: "Explain", image }, { role: "model", text: "It is" }];
  const r = await handle(viaNvidia({ action: "find", image, history }, { "x-nvidia-model": "qwen/qwen4-35b-a3b" }), s);
  assert.equal(r.headers.get("x-model"), "qwen/qwen4-35b-a3b");
  const events = (await r.text()).split("\n").filter((l) => l.startsWith("data:")).map((l) => JSON.parse(l.slice(5)).candidates[0]);
  assert.equal(events.map((e) => e.content.parts[0].text).join(""), "Add two.");
  assert.equal(events.at(-1).finishReason, "STOP");
  assert.equal(new Headers(sent[0].init.headers).get("authorization"), `Bearer ${NV}`);
  assert.match(sent[0].url, /nvidia\.com/);
  const body = JSON.parse(sent[0].init.body as string);
  assert.deepEqual(body.messages.map((m: { role: string }) => m.role), ["system", "user", "assistant", "user"]);
  assert.equal(body.messages[2].content, "It is");
  assert.equal(body.messages[3].content[0].image_url.url, `data:${image.mimeType};base64,${image.data}`);
  assert.match(body.messages[3].content[1].text, /youtube\.com\/results/);
});

test("NVIDIA is only for the tutor, without files, and never gives way to Gemini", async () => {
  const file = { uri: `${FILES}abc`, mimeType: "application/pdf", name: "Slides.pdf" };
  for (const ask of [{ action: "cards", image }, { action: "next", image, files: [file] }]) {
    const { s, calls } = server([200], { takeOne: async () => assert.fail("counted") });
    assert.equal((await handle(viaNvidia(ask), s)).status, 400);
    assert.equal(calls.length, 0);
  }
  await logged(async () => {
    for (const [status, told] of [[401, 403], [429, 503], [500, 503], [400, 502]]) {
      const { s, calls, count } = server([status]);
      assert.equal((await handle(viaNvidia({ action: "next", image }), s)).status, told);
      assert.equal(calls.length, 1);
      assert.equal(count.givenBack, 1);
    }
  });
});

test("an NVIDIA key can be tried without spending a question", async () => {
  const { s, calls } = server([200], { takeOne: async () => assert.fail("counted") });
  assert.equal((await (await handle(viaNvidia(undefined, {}, "/key"), s)).json()).works, true);
  assert.equal(JSON.parse(calls[0].init.body as string).max_tokens, 1);
});
