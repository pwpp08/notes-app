export interface Joining {
  /** Uses the code once. False when it is wrong or used up. */
  useInvite(code: string): Promise<boolean>;
  giveBackInvite(code: string): Promise<void>;
  /** Makes the account, ready to sign in to. Says why when it cannot. */
  create(email: string, password: string, name: string): Promise<"done" | "taken" | "weak" | "failed">;
}

const fail = (status: number, message: string) => Response.json({ message }, { status });

/** Codes are read out and typed over, so capitals, spaces and dashes don't matter. */
export const tidy = (code: string) => code.toUpperCase().replace(/[^A-Z0-9]/g, "");

export async function join(request: Request, server: Joining): Promise<Response> {
  if (request.method !== "POST") return fail(405, "Use POST.");
  const body = await request.json().catch(() => null);
  const { email, password, name, invite, adult } = (body ?? {}) as Record<string, unknown>;
  if (typeof email !== "string" || !/^\S+@\S+\.\S+$/.test(email) || email.length > 254) return fail(400, "That email address doesn't look right.");
  if (typeof password !== "string" || password.length < 8 || password.length > 72) return fail(400, "Choose a password of 8 to 72 characters.");
  if (typeof name !== "string" || name.length > 100) return fail(400, "That name is too long.");
  // Google's terms for the Gemini API.
  if (adult !== true) return fail(400, "The tutor is only for people of 18 or older.");
  if (typeof invite !== "string" || invite.length > 100) return fail(400, "Enter the invite code you were given.");

  const code = tidy(invite);
  if (!(await server.useInvite(code))) return fail(403, "That invite code is wrong or used up.");
  let made: Awaited<ReturnType<Joining["create"]>> = "failed";
  try {
    made = await server.create(email.trim(), password, name.trim());
  } finally {
    if (made !== "done") await server.giveBackInvite(code);
  }
  switch (made) {
    case "done":
      return Response.json({}, { status: 201 });
    case "taken":
      return fail(409, "There is already an account with that email. Sign in instead.");
    case "weak":
      return fail(400, "That password is too easy to guess. Choose another.");
    default:
      return fail(502, "The account could not be made. Try again in a minute.");
  }
}
