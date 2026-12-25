import { createClient } from "npm:@supabase/supabase-js@2";
import { userOf } from "../_shared/user.ts";
import { handle } from "./handler.ts";

const env = (name: string) => Deno.env.get(name);
const admin = createClient(env("SUPABASE_URL")!, env("SUPABASE_SERVICE_ROLE_KEY")!);
const monthlyMinutes = Number(env("VOICE_MONTHLY_MINUTES") ?? 2400);

Deno.serve((request) =>
  handle(request, {
    key: env("GEMINI_API_KEY"),
    fetch,
    userOf: userOf(admin),
    async take(user, seconds) {
      const { data, error } = await admin.rpc("take_voice_seconds", { p_user: user, p_seconds: seconds, p_limit: monthlyMinutes * 60 });
      if (error) throw error;
      return data === true;
    },
    async giveBack(user, seconds) {
      const { error } = await admin.rpc("give_back_voice_seconds", { p_user: user, p_seconds: seconds });
      if (error) console.error("give_back_voice_seconds", error.message);
    },
    async keepJob(id, job) {
      const { error } = await admin.from("voice_jobs").insert({ id, user_id: job.user, seconds: job.seconds, file: job.file });
      if (error) throw error;
    },
    async job(id) {
      const { data, error } = await admin.from("voice_jobs").select("user_id, seconds, file").eq("id", id).maybeSingle();
      if (error) throw error;
      return data && { user: data.user_id, seconds: data.seconds, file: data.file };
    },
    async dropJob(id) {
      const { data, error } = await admin.from("voice_jobs").delete().eq("id", id).select("id");
      if (error) throw error;
      return data.length === 1;
    },
  })
);
