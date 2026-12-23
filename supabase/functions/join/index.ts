import { createClient } from "npm:@supabase/supabase-js@2";
import { join } from "./handler.ts";

const env = (name: string) => Deno.env.get(name);
const admin = createClient(env("SUPABASE_URL")!, env("SUPABASE_SERVICE_ROLE_KEY")!);

Deno.serve((request) =>
  join(request, {
    async useInvite(code) {
      const { data, error } = await admin.rpc("use_invite", { p_code: code });
      if (error) throw error;
      return data === true;
    },
    async giveBackInvite(code) {
      const { error } = await admin.rpc("give_back_invite", { p_code: code });
      if (error) console.error("give_back_invite", error.message);
    },
    async create(email, password, name) {
      const { error } = await admin.auth.admin.createUser({ email, password, email_confirm: true, user_metadata: { name } });
      if (!error) return "done";
      if (error.code === "email_exists" || error.code === "user_already_exists") return "taken";
      if (error.code === "weak_password") return "weak";
      console.error("createUser", error.code, error.message);
      return "failed";
    },
  })
);
