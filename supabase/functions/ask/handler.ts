import { buildRequest, modelsFor, readAsk } from "./gemini.ts";

export interface Server {
  /** Gemini API key, from the server's secrets. */
  key: string | undefined;
  /** Who is asking, from their sign-in token, or null. */
  userOf(request: Request): Promise<string | null>;
  /** Counts one question. False when this person has used up the month. */
  takeOne(userId: string): Promise<boolean>;
  fetch: typeof fetch;
}

const API = "https://generativelanguage.googleapis.com/v1beta/models";
const BUSY = [429, 500, 503];

const fail = (status: number, message: string) => Response.json({ message }, { status });

/** Answers with Gemini's own event stream, so the app can show words as they arrive. */
export async function handle(request: Request, server: Server): Promise<Response> {
  if (request.method !== "POST") return fail(405, "Use POST.");
  if (!server.key) {
    console.error("GEMINI_API_KEY is not set");
    return fail(500, "The tutor is not set up yet.");
  }
  const user = await server.userOf(request);
  if (!user) return fail(401, "Sign in to use the tutor.");

  const ask = readAsk(await request.json().catch(() => null));
  if (typeof ask === "string") return fail(400, ask);
  if (!(await server.takeOne(user))) return fail(429, "You have used all your questions for this month.");

  const body = JSON.stringify(buildRequest(ask));
  for (const model of modelsFor(ask.action)) {
    const answer = await server.fetch(`${API}/${model}:streamGenerateContent?alt=sse`, {
      method: "POST",
      headers: { "content-type": "application/json", "x-goog-api-key": server.key },
      body,
      signal: request.signal,
    });
    if (answer.ok) {
      return new Response(answer.body, {
        headers: { "content-type": "text/event-stream", "cache-control": "no-store", "x-model": model },
      });
    }
    // Google's message stays in the server log; it can mention the project behind the key.
    console.error(model, answer.status, (await answer.text()).slice(0, 500));
    if (!BUSY.includes(answer.status)) return fail(502, "The tutor could not answer that.");
  }
  return fail(503, "The tutor is busy. Try again in a minute.");
}
