# ask

Answers "circle to ask" and the chat in the app. The app sends the circled image and an action; the function adds the key, calls Gemini and streams the answer back.

`GET ask` says how many of the month's questions are used. `POST ask/file` hands course material to Gemini, which keeps it for 48 hours, and returns the address that later questions name. `GET ask/key` says whether Google takes the key in `x-gemini-key`, and costs no question.

A person's own Gemini key comes in the header `x-gemini-key` with any call. It is then used alone and never kept; [docs/SERVER.md](../../../docs/SERVER.md) has the rules.

**NVIDIA trial.** With the header `x-nvidia-key`, the tutor's own actions (next, find, explain, check, chat) go to one of the two models in `nvidia.ts` instead, named in `x-nvidia-model`. The prompts are the same, `find` writes search links, added files are refused, and Gemini never steps in. `GET ask/key` with that header tries the key with a one-word question. The answer is turned into Gemini's stream, and `x-model` names the model.

With something circled the app also sends `pages`, pictures of the whole page with the ring on it and the one before, `where` the document is in the library, and `context`, the print around it in a PDF. `cards` takes up to four `pages` to make cards from and `avoid`, the questions there are cards for already. `scan` takes a photo of a handwritten sheet as `image` and answers with its lines, `[{box: [top, left, bottom, right], text}]` in thousandths of the photo. `figure` reads a table or chart from `image`; `context` is then the print a PDF has at that place. `transcript` takes `lines`, what speech recognition heard, and `before`, what was said just before, and answers with the misheard words, `[{line, heard, text}]`, lines counted from 1. `learner` holds what the app noticed about how somebody studies. All of these are optional, so older versions of the app keep working.

| Action | Model | Thinking |
| --- | --- | --- |
| next, explain | `gemini-3.8-flash` | low |
| check | `gemini-3.8-flash` | medium |
| find | `gemini-3.8-flash` with Google Search | low |
| cards | `gemini-3.5-flash-lite`, fixed JSON shape | low |
| scan | `gemini-3.8-flash`, fixed JSON shape | low |
| chat | `gemini-3.5-flash-lite` | medium |
| figure | `gemini-3.8-flash`, fixed JSON shape | low |
| transcript | `gemini-3.5-flash-lite`, fixed JSON shape | medium |

If one model is over its limit or busy, the other one answers. A question that gets no answer is not counted. Google's free tier has no web search, so there `find` writes search links for YouTube and Google Scholar instead. The prompts and this table live in `gemini.ts`.

## Setting it up

1. Apply `supabase/migrations`, then deploy `ask` and `join`.
2. The owner of the key adds it in the Supabase dashboard under Edge Functions, Secrets, as `GEMINI_API_KEY`. Never put it in this repository, the app, or a chat.
3. Optional: `AI_MONTHLY_LIMIT`, questions per person per month. The default is 1,000.

4. Give friends an invite code: `insert into invites (code, uses_left) values ('ABCD2345', 5)`. Codes are stored in capitals without dashes. `join` makes the account; nobody can join without a code.

Google's terms allow the free tier in the EU only for the developer's own testing. Turn on billing for the key before friends use the app. Users must be 18 or older.

All actions but `transcript` have been tried against the real API on the free tier: `scan` with typeset lines and `figure` with a made-up bar chart, both answered by Flash-Lite because Flash was busy. `find` with real web search has not, since that needs billing.
