/**
 * Whose Gemini key pays for a call. People can bring their own, which the app sends along each
 * time. It is used for that one call and never stored, and no log line may hold it.
 */
export interface Key {
  value: string;
  own: boolean;
}

/** The header a person's own key comes in. */
export const OWN_KEY = "x-gemini-key";
export const BAD_KEY = "Google does not accept your Gemini key. Check it in Settings.";
export const NO_KEY = "Add your own Gemini key in Settings to use this.";

/** What the app hears with a refusal that a key of one's own gets past. It then shows how to make one. */
export const WANTS_KEY = { ownKey: true };

/**
 * The person's own key if they sent one, otherwise the server's, or null when there is neither.
 * An own key never gives way to the server's, not even when it is wrong or used up: Google's
 * terms do not allow getting around a limit with a second key.
 */
export function keyFor(request: Request, server: string | undefined): Key | "bad" | null {
  const own = request.headers.get(OWN_KEY)?.trim();
  // Google changed the look of its keys before, so this only keeps out what can't be one.
  if (own !== undefined) return /^[\w.-]{20,300}$/.test(own) ? { value: own, own: true } : "bad";
  return server ? { value: server, own: false } : null;
}

/** For the log. Some of Google's messages quote the key. */
export const without = (key: string, text: string) => text.replaceAll(key, "[key]").slice(0, 500);

/** Whether Google refused the key itself, and not what was asked with it. */
export const refusesKey = (status: number, text: string) =>
  status === 401 ||
  // A file that was uploaded with another key is refused with 403 as well.
  (status === 403 && !/access the file/i.test(text)) ||
  (status === 400 && /API_KEY|API key/.test(text));
