// Stands in for Supabase in front of a local Postgres, so the app's own sync tests can run
// against the real functions. A token is simply the person's id. Started by run.sh.
import { createServer } from "node:http";
import pg from "pg";

const pool = new pg.Pool({ connectionString: process.env.DATABASE_URL });
const files = new Map();
const calls = {
  sync_push: ["p_rows"], sync_pull: ["p_after", "p_limit"],
  board_start: ["p_doc", "p_name", "p_type", "p_me"], board_join: ["p_code", "p_me"], board_leave: ["p_board"],
  board_push: ["p_board", "p_rows"], board_pull: ["p_board", "p_after", "p_limit"],
  board_put_file: ["p_board", "p_name", "p_data"], board_get_file: ["p_board", "p_name"],
};

createServer(async (request, response) => {
  const chunks = [];
  for await (const c of request) chunks.push(c);
  const body = Buffer.concat(chunks);
  const user = request.headers.authorization?.replace("Bearer ", "");
  const reply = (status, content) => response.writeHead(status).end(content);
  const rpc = request.url.match(/^\/rest\/v1\/rpc\/(\w+)$/)?.[1];
  const file = request.url.match(/^\/storage\/v1\/object\/(?:authenticated\/)?files\/(.+)$/)?.[1];
  if (file) {
    if (!file.startsWith(user + "/")) return reply(403, "");
    if (request.method === "POST") files.set(file, body);
    return files.has(file) ? reply(200, request.method === "GET" ? files.get(file) : "{}") : reply(400, '{"message":"Object not found"}');
  }
  if (!calls[rpc]) return reply(404, "");
  const client = await pool.connect();
  try {
    const args = JSON.parse(body);
    await client.query("insert into auth.users values ($1) on conflict do nothing", [user]);
    await client.query("begin");
    await client.query("set local role authenticated");
    await client.query("select set_config('request.jwt.sub', $1, true)", [user]);
    const values = calls[rpc].map((name) => (typeof args[name] === "object" ? JSON.stringify(args[name]) : args[name]));
    // As text, the way PostgREST does it, so numbers are not rounded on the way.
    const { rows } = await client.query(`select ${rpc}(${values.map((_, i) => "$" + (i + 1))})::text as answer`, values);
    await client.query("commit");
    reply(200, rows[0].answer ?? "null");
  } catch (e) {
    await client.query("rollback");
    console.error(rpc, e.message);
    reply(400, JSON.stringify({ message: e.message }));
  } finally {
    client.release();
  }
}).listen(8099, () => console.log("Listening on 8099"));
