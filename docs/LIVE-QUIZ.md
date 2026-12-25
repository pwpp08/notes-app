# Live quizzes with friends: a plan

Nothing here is built. The owner was asked on 25 December 2026 and said not now, so ask again before starting: it changes the server.

**What it would be.** One person opens a deck, taps Live quiz and gets a six-letter code. Friends enter it. Everybody sees the same question at the same time; when all have answered or the time is up, the right answer and the scores show, and the host goes on.

**How.**

1. The host's device makes the questions with `QuestionMaker` and keeps the answers. Only what may be seen goes out: the front and the options. The right answer follows after the round, so it cannot be read ahead.
2. Supabase Realtime carries the messages in a private channel for each game. Two small tables hold who may join: `live_games` (code, host, expiry) and `live_players`. Row rules let only signed-in players of a game read it, and a game is deleted after a day.
3. Only multiple choice, true or false and typing at first. Ordering and matching take people very different times.
4. It never changes when cards come back. Cards somebody missed can be saved to a deck afterwards, if the host allows it.

**What it takes.** Everybody needs an account and a connection. Before building: check the current limits of Supabase's free plan for Realtime, add tests to `supabase/tests`, and tell people on the privacy page (`ui/Privacy.kt`) that questions and names go to the other players.

**First step if wanted:** joining with a code and one round of multiple choice between two devices.
