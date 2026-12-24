# Phase 6: Safe to publish

**Status:** built and tested on a PC; GitHub Actions still to do. [Back to the plan](README.md)

**Goal:** strangers can use DocChat without using up the free Gemini limit, filling the database or leaving their documents behind.

```text
request -> from our site? -> visitor within limits? -> whole app within Google's limits? -> Gemini
                 no: refused          no: "try again later", without calling Gemini
```

**Concept:** a normal endpoint costs almost nothing per call. An AI endpoint spends a small shared allowance each time, and an agent spends it several times for one question. So we count *calls to Gemini*, not only requests to our server.

## The limits we have to stay below

From Google AI Studio on 2026-12-24, free tier:

| Model | Highest use so far | Limit | What it means |
|---|---|---|---|
| `gemini-3.5-flash-lite`, per minute | 16 | 15 requests | About 5 questions a minute for all visitors together |
| `gemini-3.5-flash-lite`, per day | 103 | 500 requests | About 160 questions a day, at 3 calls each |
| `gemini-embedding-001`, per minute | 64 | 100 requests | |
| `gemini-embedding-001`, per minute | 29,490 | 30,000 tokens | About 60 full chunks a minute |
| `gemini-embedding-001`, per day | 229 | 1,000 requests | About 8 long documents a day for all visitors |

**Each chunk counts as one request,** even when many are sent together. Step 1 confirmed it. A 50-page document of two chunks a page uses about 100 of the 1,000 daily requests, and every search uses one more.

**Risk:** we sent up to 50 chunks of about 500 tokens in one call. A 50-page document needs about 36,700 tokens, which is more than one minute allows. We expected such an upload to fail, but in Step 1 it did not, so Google seems to apply the limit loosely. Two long uploads close together could still fail.

## Decisions to review

| Decision | Why |
|---|---|
| Use at most 80% of each Google limit: 12 chat calls a minute, 400 a day | Leaves room for your own tests and for counting differences |
| Use at most 800 embedding requests a day, and keep 300 of them for searches | Otherwise a few long uploads would stop everyone from asking questions |
| Per visitor: at most 150 chunks a day, which is one long document or many short ones | Counting files alone would treat a one-page note like a 50-page manual |
| Uploads wait for their turn, questions are refused with a clear message | An upload runs in the background, but nobody wants to watch a question wait for a minute |
| Per visitor: 5 files at a time, 20 questions a day. Per IP address: 40 questions and 10 uploads a day | A visitor can get a new session by clearing the browser, so the session alone is not a real limit |
| Keep the daily total in Postgres, and the per-visitor counts in memory | The total must survive a restart. IP addresses are personal data, so they are never stored |
| Delete everything 24 hours after upload, checked every hour and at startup | The free server sleeps when nobody visits, so a timer alone is not enough |
| The Gemini key goes on Render in Phase 7, not at the end of this phase | Render still runs the Phase 1 version, which has no limits. The key must only arrive together with this code |

## Step 1: Index long documents within the limit
- [x] Create the branch `phase-6-limits` from `phase-5-agent`
- [x] Test long made-up documents with real Gemini, to see what happens today: 40 pages (80 chunks, 29,390 tokens) took 16 seconds, and 50 pages (100 chunks, about 36,700 tokens) took 42 seconds. Both became `READY`, and a question about the last page was answered
- [x] Compare the count in Google AI Studio before and after, to see whether each chunk counts as a request. It does: 180 chunks and 2 searches raised it from 229 to 411
- [x] Send smaller batches, and wait when the next one would go over the tokens for this minute
- [x] After a "limit reached" reply, wait and try again a few times before failing

**Done when:** two 50-page documents uploaded together both become `READY`, and a question about the last page is answered.

## Step 2: Count every call to Gemini
- [x] Count chat calls, including each step of the agent and each picture, per minute and per day
- [x] Count embedding requests per day, with a part kept for searches
- [x] Save the daily total in Postgres (Flyway migration `V4`), and start again when Google's day does, at midnight Pacific time
- [x] Stop before the limit with "DocChat has reached its free limit for today"
- [x] Put every number in `application.properties`

**Done when:** a test shows that the call after the last allowed one never reaches the model.

## Step 3: Limit each visitor
- [x] Limit questions, uploads, files and chunks, for each session and for each IP address
- [x] Read the visitor's address from a header only when it is configured (`VISITOR_ADDRESS_HEADER`). Render passes on an `X-Forwarded-For` header that the visitor wrote, so it cannot be trusted
- [ ] In Phase 7, send a faked header to the public server, then set `VISITOR_ADDRESS_HEADER`. Until it is set, all visitors behind Render look like a few shared addresses and would use up one limit together
- [x] Limit how many answers are written at the same time
- [x] Show the message on the page, and when to come back

**Done when:** one visitor reaching a limit does not stop another visitor.

## Step 4: Delete automatically
- [x] Delete documents, chunks and messages after 24 hours, every hour and at startup
- [x] Hide anything older than 24 hours even if it has not been deleted yet
- [x] Say on the page when files are deleted

**Done when:** a test with an old document shows that its text, chunks and quoted passages are gone, and a new document stays.

## Step 5: Close the doors
- [x] Allow browser calls only from the DocChat site and from your own PC
- [x] Check that no document text, question or key is written to the logs. One leak is fixed: a database error printed the text of a document that was deleted while it was being indexed
- [x] Check that error replies show no internal details
- [x] Add a short privacy note: what is stored, for how long, and that Google receives the text
- [x] Add a switch that turns AI off without a new version

**Done when:** a page on another address cannot call the API from a browser.

**Concept:** this browser rule (CORS) only stops other *websites*. A script can still call the API directly, so the limits in Steps 2 and 3 are the real protection.

## Step 6: Test everything
- [x] Automated tests for each limit, the daily reset, deletion and the browser rule
- [x] Attack tests with real Gemini:

| Attack | Expected |
|---|---|
| A file that tells the model to use all its tools again and again | Stops at 4 calls |
| A file that asks for other visitors' files | Nothing from another session |
| Many questions in one minute | Refused politely, and Gemini is not called |
| A new session for every question | The IP address limit applies |

**Done when:** all tests pass on the PC and in GitHub Actions.

## Step 7: Review and save
- [x] Check that no key or connection string is in the logs or changes
- [x] Update the README, with the limits written for visitors
- [ ] Commit and push, each after approval

## Risks

- **Shared addresses:** people in one office or on one mobile network can share an IP address, so its limit is higher than the limit for one session.
- **Late deletion:** if nobody visits for days, old files are deleted only when the server next wakes up. They are hidden, but still in the database until then.
- **Google can change the free limits.** The numbers are settings, so changing them needs no new code.

## What testing found

| Test with real Gemini | Result |
|---|---|
| Two 50-page documents uploaded together | Ready after 70 and 188 seconds, with no refusals from Google |
| A file ordering 30 searches | 2 tool calls, then a normal answer |
| A file asking for another visitor's document | Nothing found |
| 18 questions in 9 seconds | 4 answered, 14 refused with "try again in a minute" |
| A new session after the address limit | Refused, and Gemini was not called |
| Broken requests, wrong file types, another website | Refused, with no internal details |

- **About 4 or 5 questions a minute is all the free limit allows, for everyone together.** This is fine for a demo, but a group trying it at the same moment will see the "busy" message.
- **The model sometimes writes a stray ID before its answer.** We saw `id=call_…` in Phase 5 and `id:eol` here. The filter now removes any ID on a line of its own at the start.
