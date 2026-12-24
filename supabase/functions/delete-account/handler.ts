export interface Server {
  /** Who is asking, from their sign-in token, or null. */
  userOf(request: Request): Promise<string | null>;
  /** Up to 1000 names of files under this path, however deep. */
  filesOf(userId: string): Promise<string[]>;
  removeFiles(names: string[]): Promise<void>;
  /** Everything in the database goes with the user. */
  removeUser(userId: string): Promise<void>;
}

const fail = (status: number, message: string) => Response.json({ message }, { status });

/** Deletes whoever is asking. The files go first: once the user is gone, nobody could find them. */
export async function handle(request: Request, server: Server): Promise<Response> {
  if (request.method !== "POST") return fail(405, "Use POST.");
  const user = await server.userOf(request);
  if (!user) return fail(401, "Sign in first.");
  try {
    for (let names = await server.filesOf(user); names.length > 0; names = await server.filesOf(user)) {
      await server.removeFiles(names);
    }
    await server.removeUser(user);
  } catch (e) {
    console.error("delete-account", e);
    return fail(500, "The account could not be deleted. Try again.");
  }
  return Response.json({ deleted: true });
}
