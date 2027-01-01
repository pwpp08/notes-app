# The server

One Supabase project does accounts, sync, the tutor and writing out recordings. The app works without it. Everything on it comes from `supabase/`: change it there first, then apply it.

- Project: `fugpqrwsdqsvjrsskbpu`, in Frankfurt, on the free plan. The address and the publishable key in `ai/Backend.kt` are public by design; row rules and the functions decide who may do what.
- The owner has access to the dashboard. The same organization holds another project that has nothing to do with this app: never touch it.
- **A free project pauses after about a week without use.** Resume it in the dashboard.

## Functions

| Function | Does | Limit |
| --- | --- | --- |
| `ask` | Sends questions to Gemini and streams the answer. See its [README](../supabase/functions/ask/README.md) | 1,000 questions a month for each person, or `AI_MONTHLY_LIMIT`. A scanned sheet that is rewritten counts as one, and so do ten minutes of a transcript that are corrected |
| `transcribe` | Turns recordings into text with `gemini-transcribe-1` | 2,400 minutes a month for each person, or `VOICE_MONTHLY_MINUTES`; 15 minutes and 10 MB for one piece |
| `join` | Makes an account for anybody who asks, without a code. Asks for 18 or older, as Google's terms do | None, see below |
| `delete-account` | Removes a person, their rows and their files | |

**Anybody can make an account**, as many as they like: the server's address is in this public repository, and no confirmation by mail or limit on sign-ups stands in the way. The monthly limits are for each account, so they don't cap what strangers can use on the server's Gemini key, and storage is not capped by account either. Deleting the secret `GEMINI_API_KEY` is what stops strangers using that key (see Secrets).

All have `verify_jwt = false` in `config.toml` because each checks by itself who is calling. Keep it that way when deploying, and keep that check.

### NVIDIA, on trial

With the header `x-nvidia-key` the tutor's own actions (`next`, `find`, `explain`, `check`, `chat`) go to a model at NVIDIA instead of Gemini. `x-nvidia-model` names one from the list in `ask/nvidia.ts`; the app has the same list in `ai/Nvidia.kt`. **Change both together.** NVIDIA changes what it hosts: [its list](https://integrate.api.nvidia.com/v1/models) is open to anyone, but says nothing about which models read pictures, so look at each model's card on build.nvidia.com.

- The key is kept like a person's Gemini key (encrypted on the device, sent with each call, logged nowhere). It never goes to Google and the Gemini key never goes to NVIDIA.
- Nothing stands in for the chosen model, and Gemini never steps in, so that answers can be compared. Added files are refused, since they live at Google. `find` writes search links.
- A question counts against the same monthly limit.
- NVIDIA's free trial records what is sent, may use it to improve its products, asks for no personal or confidential data and does not allow production use. It is here to compare answers, not for everyday use.
- A server without this would answer with Gemini. The app checks `x-model` and says so instead of showing that answer.

## Tables

- `ai_usage`, `voice_usage`: what each person used this month. A question without an answer is given back.
- `voice_jobs`: who started which transcription, so that nobody fetches another person's text.
- `invites`: codes from when joining needed one. Nothing reads it any more.
- `sync_heads`, `sync_rows`: everybody's own rows, as the app sent them. The server does not know the app's tables, so a new table in the app needs nothing here.
- `boards`, `board_people`, `board_rows`, `board_files`: documents that several people write on, pictures included. Nobody can read these tables directly; the functions `board_*` check who takes part. 10 boards for each person, 20 people and 40 MB for each board. One that was not changed for 30 days goes when anybody starts a new one.
- The private bucket `files`: pictures, PDFs and recordings, in a folder for each person, up to 50 MB each.

## Secrets

`GEMINI_API_KEY`, for whoever brings no key of their own to `ask` and `transcribe`, is typed in by the owner in the dashboard, under Edge Functions, Secrets. It is never in this repository, in the app or in a chat. The functions also use what Supabase provides by itself.

### People's own Gemini keys

In the app's settings people can enter a Gemini key of their own. The tutor, automatic flashcards and transcribing then use it, and with it their own limit at Google.

- The app sends it with each call in the header `x-gemini-key`, over HTTPS. The function uses it for that call and keeps it nowhere. `_shared/key.ts` does all of this for both functions; a new function that calls Gemini must use it too.
- **A key never fills in for another one.** Whoever sends their own is never answered with the server's, not even when theirs is wrong or used up. Google's [terms](https://developers.google.com/terms), 2d, forbid getting around a limit.
- Whoever has none uses the server's key. **Delete the secret `GEMINI_API_KEY` once everybody has their own**, and nobody shares a limit any more; people without one are then told to add theirs.
- It is in no log. Supabase writes down only headers from a list of its own; a made-up `x-gemini-key` was sent on 25 December 2026 and did not show up in `function_edge_logs`. Google's error messages can quote a key, so log them through `without()`.
- On the device it is encrypted with Android's key store, in `noBackupFilesDir` (`ai/OwnKey.kt`), so it is in no backup and no sync. Signing out or deleting the account removes it. Each device needs it entered once.
- The monthly limits above only count what the server's key pays for (and questions to NVIDIA). Whoever uses their own is held to Google's limits alone.
- When the server's key has no quota left, or somebody's month is used up, `ask` and `transcribe` say `"ownKey": true` with the refusal, and the app opens the dialog that tells how to make a key (`OutOfQuota` in `ai/OwnKeyDialog.kt`).
- What was uploaded with one key can't be read with another, so `local_uploads` says which key a file went up with.

## What people are told

`ui/Privacy.kt` in the app tells people where their notes go. Keep it true to this page. Its lines rest on:

- Sync starts on signing in and copies every table and file but those that begin with `local_`, chats with the tutor included. They are encrypted on the way, but the owner of the project can read them.
- A shared page is on the server until its owner stops sharing or 30 days pass. Whoever has the code and an account can read and change it.
- `ask` and `transcribe` keep no questions, answers or sound, only counts. `transcribe` deletes the sound at Google when the text is fetched. Files for the tutor stay at Google for 48 hours.
- Google keeps questions and answers for [55 days](https://ai.google.dev/gemini-api/docs/usage-policies) against misuse, and in the EU does not improve its products with them, on the free tier either ([terms](https://ai.google.dev/gemini-api/terms)).
- A photo of paper goes to `ask` only when somebody signed in picks their own handwriting for it. It is not kept.
- Correcting a transcript sends its text, the document's name, the handwriting as text and the print of the pages written on during the recording to `ask`. It follows from tapping Transcribe or Correct text.
- ML Kit reads handwriting on the device and [sends Google figures about its own work](https://developers.google.com/ml-kit/terms), which its terms ask us to say.
- Android's own backup takes the app's files while they are [below 25 MB](https://developer.android.com/identity/data/autobackup).

## Common jobs

- **Forgotten password:** there is no reset and no confirmation by mail, because Supabase's built-in mail only reaches the project's own team. Set a new one with `auth.admin.updateUserById` and the service key, on the owner's own machine.
- **Deploy a function:** `supabase functions deploy <name>` from the repository's root, with the [Supabase CLI](https://supabase.com/docs/guides/cli) signed in as the owner.
- **Change the database:** a new file in `supabase/migrations`, tested with `supabase/tests/run.sh`, then applied. Never edit one that was applied.
- **Start over elsewhere:** make a project, apply all migrations in order, deploy the four functions, set the secret, and change the address and key in `ai/Backend.kt` and the id in `config.toml`.

## Gemini

- Cards can be asked for with `modes`, some of the quiz modes in `CARD_MODES`. The answer may then carry `wrong` options. Without `modes` they are plain question and answer, as older apps get them.
- Harder questions go to `gemini-3.8-flash`, chat and cards to `gemini-3.5-flash-lite`. When one is busy or over its limit the other answers. On the free tier Flash was often busy.
- `figure`, for "Make digital", reads a table or chart with Flash. The app sends the picture and the print that a PDF has there, and it counts as one question.
- `transcript` finds misheard words in what `transcribe` wrote out, with Flash-Lite. The app sends the text in numbered lines and puts the corrections in itself.
- The free tier has no web search, so Find writes search links. With billing it searches, which has not been tried.
- **Billing has to be on before friends in the EU use the tutor.** Google's [terms](https://ai.google.dev/gemini-api/terms) allow the free tier there only for the developer's own use. This is about the server's key; somebody's own is between them and Google.
- **When billing goes on, turn logging off** in Google AI Studio, under Logs and Datasets. It is [on by default](https://ai.google.dev/gemini-api/docs/logs-policy) for new projects with billing, and would show the owner what friends ask.
- Writing out recordings costs about $0.19 for an hour of sound with billing, as worked out in December 2026.
- Sound goes up as m4a in pieces of ten minutes. Raw AAC does not say how long it is, and Google then dropped the end.
