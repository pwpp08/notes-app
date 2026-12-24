import { createClient } from "npm:@supabase/supabase-js@2";
import { handle } from "./handler.ts";

const env = (name: string) => Deno.env.get(name);
const admin = createClient(env("SUPABASE_URL")!, env("SUPABASE_SERVICE_ROLE_KEY")!);
const monthlyLimit = Number(env("AI_MONTHLY_LIMIT") ?? 200);

Deno.serve((request) =>
  handle(request, {
    key: env("GEMINI_API_KEY"),
    fetch,
    async userOf(request) {
      const token = request.headers.get("authorization")?.replace(/^Bearer /i, "");
      if (!token) return null;
      const { data } = await admin.auth.getUser(token);
      return data.user?.id ?? null;
    },
    async takeOne(userId) {
      const { data, error } = await admin.rpc("take_ai_question", { p_user: userId, p_limit: monthlyLimit });
      if (error) throw error;
      return data === true;
    },
    async giveBack(userId) {
      const { error } = await admin.rpc("give_back_ai_question", { p_user: userId });
      if (error) console.error("give_back_ai_question", error.message);
    },
    async usage(userId) {
      const month = `${new Date().toISOString().slice(0, 7)}-01`;
      const { data, error } = await admin.from("ai_usage").select("questions").eq("user_id", userId).eq("month", month).maybeSingle();
      if (error) throw error;
      return { used: data?.questions ?? 0, limit: monthlyLimit };
    },
  })
);
