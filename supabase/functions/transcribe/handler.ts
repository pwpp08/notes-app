import { secondsOf } from "./aac.ts";

export interface Job {
  user: string;
  seconds: number;
  /** Gemini's name for the uploaded sound, to delete it afterwards. */
  file: string;
}

export interface Server {
  /** Gemini API key, from the server's secrets. */
  key: string | undefined;
  /** Who is asking, from their sign-in token, or null. */
  userOf(request: Request): Promise<string | null>;
  /** Counts seconds of sound. False when they no longer fit in this person's month. */
  take(user: string, seconds: number): Promise<boolean>;
  /** Takes back what was not written out. */
  giveBack(user: string, seconds: number): Promise<void>;
  keepJob(id: string, job: Job): Promise<void>;
  job(id: string): Promise<Job | null>;
  /** True only for the first call, so that nothing is given back twice. */
  dropJob(id: string): Promise<boolean>;
  fetch: typeof fetch;
}

export const MODEL = "gemini-transcribe-1";
const API = "https://generativelanguage.googleapis.com/v1beta";
const UPLOAD = "https://generativelanguage.googleapis.com/upload/v1beta/files";
const FILES = `${API}/files/`;
const MAX_BYTES = 10_000_000;
// Longer ones come back with their end missing, and nothing says so. The app sends ten minutes at a time.
const MAX_SECONDS = 15 * 60;

const fail = (status: number, message: string) => Response.json({ message }, { status });
const BUSY = "Google is busy, or today's free limit is used up. Try again later.";

/**
 * POST with plain AAC frames starts writing them out and gives an id. GET ?id= says 202 while
 * that is going on, then 200 with [start, end, word] for every word, once.
 * It takes two calls because Supabase ends a request after 150 seconds.
 */
export async function handle(request: Request, server: Server): Promise<Response> {
  if (!["GET", "POST"].includes(request.method)) return fail(405, "Use GET or POST.");
  const user = await server.userOf(request);
  if (!user) return fail(401, "Sign in to turn recordings into text.");
  const key = server.key;
  if (!key) {
    console.error("GEMINI_API_KEY is not set");
    return fail(500, "Turning recordings into text is not set up yet.");
  }
  const google = (url: string, init: RequestInit = {}) =>
    server.fetch(url, { ...init, headers: { "x-goog-api-key": key, "api-revision": "2026-05-20", ...(init.headers as Record<string, string>) } });
  return request.method === "POST" ? start(request, server, user, google) : result(request, server, user, google);
}

type Google = (url: string, init?: RequestInit) => Promise<Response>;

async function start(request: Request, server: Server, user: string, google: Google): Promise<Response> {
  // Checked before reading the body, and again after, since the first is only what the sender says.
  if (Number(request.headers.get("content-length") ?? 0) > MAX_BYTES) return fail(413, "The recording is too large.");
  const sound = new Uint8Array(await request.arrayBuffer());
  if (sound.length > MAX_BYTES) return fail(413, "The recording is too large.");
  const length = secondsOf(sound);
  if (length === null) return fail(400, "This is not a recording from the app.");
  if (length > MAX_SECONDS) return fail(413, "The recording is too long.");
  const seconds = Math.ceil(length);
  if (!(await server.take(user, seconds))) return fail(429, "You have used up this month's minutes for turning recordings into text.");

  let file: string | null = null;
  let id: string | null = null;
  try {
    file = await upload(sound, google);
    const reply = file === null ? null : await google(`${API}/interactions`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        model: MODEL,
        background: true,
        input: [{ type: "audio", uri: `${API}/${file}`, mime_type: "audio/aac" }],
        // Without a language, Gemini finds out by itself and follows when it changes.
        generation_config: { transcription_config: { mode: { type: "verbatim", timestamp_granularities: ["word"] } } },
      }),
    });
    if (reply && !reply.ok) console.error("start", reply.status, (await reply.text()).slice(0, 500));
    if (file && reply?.ok) {
      const given = (await reply.json()).id;
      if (typeof given === "string" && /^(interactions\/)?[\w.~-]+$/.test(given)) {
        id = given.replace(/^interactions\//, "");
        await server.keepJob(id, { user, seconds, file });
        return Response.json({ id }, { status: 202 });
      }
      console.error("start", "no id");
    }
  } catch (e) {
    console.error("start", String(e));
  }
  await server.giveBack(user, seconds);
  await clean(google, id, file);
  return fail(503, BUSY);
}

async function result(request: Request, server: Server, user: string, google: Google): Promise<Response> {
  const id = new URL(request.url).searchParams.get("id") ?? "";
  const job = /^[\w.~-]+$/.test(id) ? await server.job(id) : null;
  // The same answer for someone else's as for none at all.
  if (!job || job.user !== user) return fail(410, "This text is no longer available. Start again.");
  const reply = await google(`${API}/interactions/${id}`);
  if (!reply.ok) {
    console.error("result", reply.status, (await reply.text()).slice(0, 500));
    if (reply.status !== 404) return Response.json({}, { status: 202 });
  }
  const state = reply.ok ? await reply.json() : { status: "gone" };
  if (state.status === "in_progress" || state.status === "queued") return Response.json({}, { status: 202 });
  const words = state.status === "completed" ? wordsOf(state) : null;
  if (!words) console.error("result", state.status, JSON.stringify(state.errors ?? null).slice(0, 500));
  const first = await server.dropJob(id);
  if (!words && first) await server.giveBack(job.user, job.seconds);
  await clean(google, id, job.file);
  return words ? Response.json({ words }) : fail(503, BUSY);
}

/** Every word with its times in milliseconds, or null when there is text but no times to go with it. */
export function wordsOf(interaction: { steps?: { content?: { text?: string; annotations?: Record<string, unknown>[] }[] }[] }): [number, number, string][] | null {
  const ms = (offset: unknown) => (typeof offset === "string" && /^\d+(\.\d+)?s$/.test(offset) ? Math.round(parseFloat(offset) * 1000) : null);
  const words: [number, number, string][] = [];
  let said = false;
  for (const content of (interaction.steps ?? []).flatMap((s) => s.content ?? [])) {
    said ||= !!content.text?.trim();
    for (const a of content.annotations ?? []) {
      if (a.type !== "word_info" || typeof a.text !== "string" || !a.text.trim()) continue;
      // Zero may be left out, as Google's formats do with all that is empty.
      const start = a.start_offset === undefined ? 0 : ms(a.start_offset);
      if (start === null) continue;
      words.push([start, Math.max(start, ms(a.end_offset) ?? start), a.text.trim()]);
    }
  }
  return said && words.length === 0 ? null : words;
}

/** Hands the sound to Gemini. Gives its name there, "files/...", or null when it was refused. */
async function upload(sound: Uint8Array, google: Google): Promise<string | null> {
  const start = await google(UPLOAD, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-goog-upload-protocol": "resumable",
      "x-goog-upload-command": "start",
      "x-goog-upload-header-content-length": String(sound.length),
      "x-goog-upload-header-content-type": "audio/aac",
    },
    body: JSON.stringify({ file: { display_name: "recording" } }),
  });
  const to = start.headers.get("x-goog-upload-url");
  if (!start.ok || !to) {
    console.error("upload start", start.status, (await start.text()).slice(0, 500));
    return null;
  }
  const done = await google(to, { method: "POST", headers: { "x-goog-upload-offset": "0", "x-goog-upload-command": "upload, finalize" }, body: sound });
  if (!done.ok) {
    console.error("upload", done.status, (await done.text()).slice(0, 500));
    return null;
  }
  let { file } = await done.json();
  // Google looks sound through before it can be used, which takes a few seconds.
  for (let i = 0; i < 20 && file?.state === "PROCESSING"; i++) {
    await new Promise((r) => setTimeout(r, 2000));
    const look = await google(`${API}/${file.name}`);
    if (look.ok) file = await look.json();
  }
  if (typeof file?.uri !== "string" || !file.uri.startsWith(FILES) || (file.state && file.state !== "ACTIVE")) {
    console.error("upload", "not usable", file?.state);
    return null;
  }
  return `files/${file.uri.slice(FILES.length)}`;
}

/** Recordings of people should not lie around at Google longer than needed. If this fails, Google deletes the sound after two days. */
async function clean(google: Google, id: string | null, file: string | null) {
  const urls = [id && `${API}/interactions/${id}`, file && `${API}/${file}`].filter((u): u is string => !!u);
  await Promise.all(urls.map((u) => google(u, { method: "DELETE" }).catch((e) => console.error("clean", String(e)))));
}
