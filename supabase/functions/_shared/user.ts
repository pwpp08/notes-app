import type { SupabaseClient } from "npm:@supabase/supabase-js@2";

/** Who is asking, from their sign-in token, or null. */
export const userOf = (admin: SupabaseClient) => async (request: Request): Promise<string | null> => {
  const token = request.headers.get("authorization")?.replace(/^Bearer /i, "");
  if (!token) return null;
  const { data } = await admin.auth.getUser(token);
  return data.user?.id ?? null;
};
