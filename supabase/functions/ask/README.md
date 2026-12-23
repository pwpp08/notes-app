# ask

Answers "circle to ask" in the app. The app sends the circled image and an action; the function adds the key, calls Gemini and streams the answer back.

| Action | Model | Thinking |
| --- | --- | --- |
| next, explain | `gemini-3.8-flash` | low |
| check | `gemini-3.8-flash` | medium |
| find | `gemini-3.8-flash` with Google Search | low |
| cards | `gemini-3.5-flash-lite`, fixed JSON shape | low |
| chat | `gemini-3.5-flash-lite` | medium |

If one model is over its limit or busy, the other one answers. The prompts and this table live in `gemini.ts`.

## Setting it up

1. Apply `supabase/migrations`, then deploy the function.
2. The owner of the key adds it in the Supabase dashboard under Edge Functions, Secrets, as `GEMINI_API_KEY`. Never put it in this repository, the app, or a chat.
3. Optional: `AI_MONTHLY_LIMIT`, questions per person per month. The default is 200.

Google's terms allow the free tier in the EU only for the developer's own testing. Turn on billing for the key before friends use the app. Users must be 18 or older.

Not yet run against the real API. Check each action, `find` above all, when the key is in place.
