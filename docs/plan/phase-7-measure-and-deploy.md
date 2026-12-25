# Phase 7: Measure and deploy

**Status:** done on 2026-12-25. Live at <https://nethaji-moorthi.github.io/docchat/>. [Back to the plan](README.md)

**Goal:** a measured accuracy that can be shown to others, and the complete DocChat running on a public address.

```text
visitor -> page on GitHub Pages -> API on Render -> Neon (production) and Gemini
```

## Decision: who may use the free version

**Decided on 2026-12-25: option A.** DocChat stays free and is not offered in the EEA, Switzerland or the UK.

[Google's terms](https://ai.google.dev/gemini-api/terms) (effective 2026-03-23) say:

- "You may use only Paid Services when making API Clients available to users in the European Economic Area, Switzerland, or the United Kingdom."
- The API must not be used in a site "directed towards or is likely to be accessed by individuals under the age of 18."

| Option | Cost | Effect |
|---|---|---|
| **A. Free, not offered in those regions (chosen)** | None | The server refuses uploads and questions from there, and the page says why. A recruiter in London sees the page, screenshots and recording, but cannot try it |
| B. Paid tier with a low spending limit | Small, but a card is needed. To be worked out from current prices before choosing | Works everywhere, and the paid terms for data apply |

With either option, the page says that DocChat is for adults and for professional use. This is our reading of the terms, not legal advice.

## Other decisions to review

| Decision | Why |
|---|---|
| Check answers with fixed rules, then read them ourselves | Asking another model to judge costs calls and can be wrong too |
| Measure both the agent and the fixed search | Shows whether the extra calls are worth it |
| Turn off automatic deployment on Render while merging | Otherwise every one of the five merges deploys a half-finished version |
| Merge the pull requests in order, with merge commits | Each one builds on the one before. Squashing would cause conflicts |
| The Gemini key is added last | Until then the public site cannot spend anything |
| You type the secrets into Render yourself | They never appear in the chat or in Git |

## Step 1: Measure the answers
- [x] Create the branch `phase-7-measure` from `phase-6-limits`
- [x] Write 20 questions with their right answers and pages (`evaluation/questions.json`):

| Kind | Questions |
|---|---|
| One fact, asked in different words than the document uses | 8 |
| A fact in a photo or on a scanned page | 3 |
| Two documents, or two facts | 3 |
| A follow-up question | 2 |
| Not in the documents | 4 |

- [x] You check that the questions are fair
- [x] Record for each: was the right page found, is the answer right, is the right page cited, and how long did it take
- [x] Run the agent and the fixed search: both 20 of 20 right and 16 of 16 pages, with a median of 5.9 s for the agent and 1.9 s for the fixed search
- [x] Read all 40 answers. One rule was too strict ("one-year" against "one year"), so it was corrected and the saved answers scored again
- [x] Decided 2026-12-25: the agent stays the default for now. This test is too easy to separate the two on accuracy, and it has no "list my files" or summary questions, where the agent did better in Phase 5
- [x] Compare chunks of 500 tokens with 250 tokens on a long document (20 similar pages, 14 questions, `evaluation/questions-long.json`). Right answers with 500 tokens: fixed search 6, agent 8. With 250 tokens: 6 and 6, plus 5 wrong facts where 500 tokens gave none. 500 stays
- [x] Make chunk size and number of results settings (`docchat.search.*`), all 52 backend tests pass
- [x] Repeat the page's title in every later chunk of that page. Cause of most mistakes: lower chunks say only "this machine". All 53 backend tests pass
- [x] Repeat the long test with the titles, fixed search: 13 of 14 right, up from 6, and no wrong facts. The miss is a search for an exact part number
- [x] Repeat it with the agent: 14 of 14 right and 12 of 12 pages, up from 8 and 7. Median 6.3 s
- [x] Try `gemini-3.8-flash` again. No answers: first overloaded, then Google refused every call, because the free tier allows only 20 requests a day for this model (seen on 2026-12-25). `gemini-3.5-flash-lite` stays, with 500 a day

**Done when:** a results table is in the README, including what went wrong.

**Concept:** an *evaluation* is a test suite for answers. A normal test passes or fails, but a model can answer differently each time, so we report "18 of 20" instead of "it works".

## Step 2: Prepare the page and the server
- [x] Let the production page call the Render address, while development keeps using your PC
- [x] Write the GitHub Actions workflow that publishes the page to `https://nethaji-moorthi.github.io/docchat/`. It is started by hand from `main`, so a merge does not publish a page before its server is ready. It has not run yet
- [x] Add the region rule from the decision above, and the note about age and use. The server refuses uploads, questions, summaries and searches with status 451, and the page explains why
- [x] Check the production build in a browser at `/docchat/` with the API on another address, once with the time zone of India and once of London. All 77 backend and 34 frontend tests pass
- [x] Commit and push, each after approval. Pull request #6 passed both test runs on GitHub

**Done when:** the production build works from the `/docchat/` address on the PC.

**Limit of the region rule:** it uses the time zone of the browser, because neither Render nor Cloudflare promises a header with the visitor's country. A visitor who changes the time zone gets through. Step 5 checks whether a trustworthy country header exists, which `VISITOR_COUNTRY_HEADER` would then add.

## Step 3: Set up production
- [x] You turn off **Auto-Deploy** on Render
- [x] You copy the connection details of the Neon `production` branch into Render: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- [x] You add `ALLOWED_ORIGINS` (`https://nethaji-moorthi.github.io`, without `/docchat/`) and `GEMINI_CHAT_MODEL` (`gemini-3.5-flash-lite`), but **not** the Gemini key
- [x] You choose **GitHub Actions** as the source under Settings, Pages

**Done when:** all settings are in place and the live site is still the old version.

## Step 4: Merge and deploy
- [x] Merge the pull requests in order, each after its tests pass and after approval. `main` has exactly the tested files
- [x] Deploy once on Render. The tables are created when the app starts. The first try failed because `DB_URL` contained the user name and password; it must hold only the host and database name
- [x] Check the live server without a key: the database answers, chat says that AI is not configured, other websites are refused, and so are questions with a London time zone
- [x] Change the database password of production and `dev`, because the old one appeared in an error message
- [x] Start the workflow **Publish the page** on GitHub, after the server runs the new version
- [x] Check that the page opens, wakes the server and says that AI is not configured. Checked in a real browser at three widths, and with a London time zone

**Done when:** the public page and server run the new version, still without a key.

**If it fails:** Render can go back to the earlier deployment, and the earlier version does not use the database.

## Step 5: Turn on AI and test before sharing
- [x] Set the limit per internet address to 1 for the test, then you add the Gemini key. First live answer: right, page 3 cited, 8 seconds
- [x] Ask one question, then try again with a new session and a faked address header. All refused: a faked `CF-Connecting-IP` is blocked before it reaches DocChat, and faked `X-Forwarded-For` and `True-Client-IP` headers make no difference
- [x] Ask one question from another network, such as a phone on mobile data. It was answered and the second one refused, so each visitor has a limit of their own
- [x] Set `VISITOR_ADDRESS_HEADER` to `CF-Connecting-IP`, and set the limit back to 40. More than one question works again
- [x] Check the region rule. A London time zone is refused. `VISITOR_COUNTRY_HEADER` is set to `CF-IPCountry`, and a faked country from India changed nothing. Not proven: that the real country arrives. That needs a visit from Europe, for example with a VPN
- [x] Upload a 50-page PDF and a PDF with 10 scanned pages, and watch the memory (512 MB). Ready after 78 and 131 seconds, no restart, and a question about each was answered with the right page. Then two 10-page scans and a 50-page PDF at the same moment: files are processed one at a time, all ready after 280 seconds, no restart, three right answers. Render shows no memory chart on the free plan, so the room left is unknown
- [x] Measure how long the server takes to wake up: about 95 seconds. Render first answered with two 502 error pages; the page treats those as "not ready yet" and keeps trying for 3 minutes
- [x] Check in Render's log whether the 502 is a normal part of waking up, or a failed first start. The app started once and without memory errors, so it is part of waking up
- [x] Try it on a phone and in Firefox. Both work. Safari and a screen reader are not tested

**Done when:** a stranger could use the site safely.

## Risks

- **Memory:** turning scanned pages into pictures has only been tested on the PC. If 512 MB is not enough, we lower the picture size or the number of scanned pages.
- **Slow start:** the app took 35 to 55 seconds to start on the PC, and the free server has far less computing power. The page already explains the wait.
- **The faked address test fails:** then the limit per address stays off, and the limits for all visitors together still protect the free allowance.
- **Google can change its terms or limits.** `AI_ENABLED=false` pauses DocChat at once.
