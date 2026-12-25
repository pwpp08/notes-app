import { attemptsFor, buildRequest, FILE_TYPES, FILES, readAsk } from "./gemini.ts";

export interface Server {
  /** Gemini API key, from the server's secrets. */
  key: string | undefined;
  /** Who is asking, from their sign-in token, or null. */
  userOf(request: Request): Promise<string | null>;
  /** Counts one question. False when this person has used up the month. */
  takeOne(userId: string): Promise<boolean>;
  /** Takes back a question that got no answer. */
  giveBack(userId: string): Promise<void>;
  /** How many questions this person has asked this month, and how many they may. */
  usage(userId: string): Promise<{ used: number; limit: number }>;
  fetch: typeof fetch;
  /** How long a model may stay silent before the next one is asked, in milliseconds. */
  patience?: number;
}

const API = "https://generativelanguage.googleapis.com/v1beta/models";
const UPLOAD = "https://generativelanguage.googleapis.com/upload/v1beta/files";
const MAX_UPLOAD = 20_000_000;
const BUSY = [429, 500, 503];

const fail = (status: number, message: string) => Response.json({ message }, { status });

/**
 * GET says how much of the month is used. POST .../file uploads course material.
 * Any other POST asks a question.
 */
export async function handle(request: Request, server: Server): Promise<Response> {
  if (!["GET", "POST"].includes(request.method)) return fail(405, "Use GET or POST.");
  const user = await server.userOf(request);
  if (!user) return fail(401, "Sign in to use the tutor.");
  if (request.method === "GET") return Response.json(await server.usage(user));
  const key = server.key;
  if (!key) {
    console.error("GEMINI_API_KEY is not set");
    return fail(500, "The tutor is not set up yet.");
  }
  if (new URL(request.url).pathname.endsWith("/file")) return upload(request, server.fetch, key);
  return answer(request, server, key, user);
}

/** Answers with Gemini's own event stream, so the app can show words as they arrive. */
async function answer(request: Request, server: Server, key: string, user: string): Promise<Response> {
  const ask = readAsk(await request.json().catch(() => null));
  if (typeof ask === "string") return fail(400, ask);
  if (!(await server.takeOne(user))) return fail(429, "You have used all your questions for this month.");

  const attempts = attemptsFor(ask.action);
  // Google's busy spells often pass in a second, so the list is gone through once more.
  attempts.push(...attempts.filter((a) => !a.search));
  for (const [i, { model, search }] of attempts.entries()) {
    if (request.signal.aborted) break;
    // A busy model can also keep a question waiting without a word. Then the next one is
    // quicker. Checking takes the most thought and a scan the most reading, so they get longer.
    const patience = new AbortController();
    const timer = setTimeout(() => patience.abort(), i === attempts.length - 1 ? 60_000 : server.patience ?? (["check", "scan"].includes(ask.action) ? 12_000 : 7_000));
    let reply: Response;
    try {
      reply = await server.fetch(`${API}/${model}:streamGenerateContent?alt=sse`, {
        method: "POST",
        headers: { "content-type": "application/json", "x-goog-api-key": key },
        body: JSON.stringify(buildRequest(ask, search)),
        signal: AbortSignal.any([request.signal, patience.signal]),
      });
    } catch (e) {
      console.error(model, patience.signal.aborted ? "kept us waiting" : String(e));
      continue;
    } finally {
      // Only the wait for the first words is limited, not the answer.
      clearTimeout(timer);
    }
    if (reply.ok) {
      return new Response(reply.body, {
        headers: { "content-type": "text/event-stream", "cache-control": "no-store", "x-model": model },
      });
    }
    // Google's message stays in the server log; it can mention the project behind the key.
    console.error(model, reply.status, (await reply.text()).slice(0, 500));
    // Search is refused outright on the free tier; the next attempt does without.
    if (!search && !BUSY.includes(reply.status)) {
      await server.giveBack(user);
      return fail(502, "The tutor could not answer that.");
    }
  }
  await server.giveBack(user);
  return fail(503, "The tutor is busy. Try again in a minute.");
}

/**
 * Hands a file to Gemini, which keeps it for 48 hours. Questions then only name it, so slides
 * cross the student's connection once and not with every question.
 */
async function upload(request: Request, send: typeof fetch, key: string): Promise<Response> {
  const mimeType = request.headers.get("content-type") ?? "";
  if (!FILE_TYPES.includes(mimeType)) return fail(400, "The tutor can read PDFs, text and pictures.");
  // Checked before reading the body, and again after, since the first is only what the sender says.
  if (Number(request.headers.get("content-length") ?? 0) > MAX_UPLOAD) return fail(413, "The file is larger than 20 MB.");
  const bytes = await request.arrayBuffer();
  if (bytes.byteLength > MAX_UPLOAD) return fail(413, "The file is larger than 20 MB.");
  if (bytes.byteLength === 0) return fail(400, "The file is empty.");

  const start = await send(UPLOAD, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-goog-api-key": key,
      "x-goog-upload-protocol": "resumable",
      "x-goog-upload-command": "start",
      "x-goog-upload-header-content-length": String(bytes.byteLength),
      "x-goog-upload-header-content-type": mimeType,
    },
    body: JSON.stringify({ file: { display_name: "course material" } }),
  });
  const to = start.headers.get("x-goog-upload-url");
  if (!start.ok || !to) return refused("upload start", start);
  const done = await send(to, {
    method: "POST",
    headers: { "x-goog-upload-offset": "0", "x-goog-upload-command": "upload, finalize" },
    body: bytes,
  });
  if (!done.ok) return refused("upload", done);
  const { file } = await done.json();
  if (typeof file?.uri !== "string" || !file.uri.startsWith(FILES) || file.state === "FAILED") return fail(502, "The tutor could not read that file.");
  return Response.json({ uri: file.uri, mimeType, expiresAt: file.expirationTime });
}

async function refused(step: string, reply: Response) {
  console.error(step, reply.status, (await reply.text()).slice(0, 500));
  return BUSY.includes(reply.status)
    ? fail(503, "The tutor is busy. Try again in a minute.")
    : fail(502, "The tutor could not read that file.");
}
