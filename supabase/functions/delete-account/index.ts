import { createClient } from "npm:@supabase/supabase-js@2";
import { handle } from "./handler.ts";

const env = (name: string) => Deno.env.get(name);
const admin = createClient(env("SUPABASE_URL")!, env("SUPABASE_SERVICE_ROLE_KEY")!);
const files = admin.storage.from("files");

Deno.serve((request) =>
  handle(request, {
    async userOf(request) {
      const token = request.headers.get("authorization")?.replace(/^Bearer /i, "");
      if (!token) return null;
      const { data } = await admin.auth.getUser(token);
      return data.user?.id ?? null;
    },
    async filesOf(userId) {
      // Files are kept as <person>/<folder>/<name>, and a listing shows one level at a time.
      const { data: folders, error } = await files.list(userId);
      if (error) throw error;
      for (const folder of folders) {
        const { data, error } = await files.list(`${userId}/${folder.name}`, { limit: 1000 });
        if (error) throw error;
        if (data.length > 0) return data.map((file) => `${userId}/${folder.name}/${file.name}`);
      }
      return [];
    },
    async removeFiles(names) {
      const { data, error } = await files.remove(names);
      if (error) throw error;
      // Without this, a file that cannot be removed would be asked for again without end.
      if (data.length === 0) throw new Error("No files were removed");
    },
    async removeUser(userId) {
      const { error } = await admin.auth.admin.deleteUser(userId);
      if (error) throw error;
    },
  })
);
