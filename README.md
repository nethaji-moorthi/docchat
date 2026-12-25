# DocChat

Upload a document, ask questions about it, and see the page each answer came from.

**Try it: <https://nethaji-moorthi.github.io/docchat/>**. The free server sleeps when nobody uses it, so the first visit can take about two minutes.

Built with Java 21, Spring Boot, Spring AI, Gemini, Postgres with pgvector, and Angular.

## Who can use it

DocChat is for adults (18+) and for professional use. It runs on the free version of Google Gemini, which [Google's terms](https://ai.google.dev/gemini-api/terms) do not allow for apps offered in the European Economic Area, Switzerland or the United Kingdom. From there, the page opens but uploads and questions are refused. DocChat uses the time zone of the browser to decide. With the paid version of Gemini, set `REGION_RULE=false`.

## Limits

DocChat runs on free services, so everyone shares a small daily allowance. When you reach a limit, the page tells you which one.

| What | Limit |
|---|---|
| File types | PDF, Word (.docx), plain text, JPEG, PNG and WebP |
| File size | 10 MB |
| PDF length | 50 pages, of which up to 10 can be scanned |
| Files at a time | 5. Delete one to upload another |
| Questions | 20 a day. A summary counts as a question |
| Text you can upload | About 75 full pages a day |
| People sharing one internet address, such as an office | 40 questions and 10 uploads a day together |

All visitors together can use about 400 AI calls, 250 full pages of uploads and 300 searches a day. One question usually takes 2 or 3 AI calls. If the site is busy, wait a minute and try again. If the daily allowance is used up, come back the next day. The day starts at midnight Pacific time.

**Your files:** documents and chats disappear from the page after 24 hours and are then deleted. You can delete them yourself at any time. Do not upload confidential files, because the text is sent to Google Gemini and Google may use it to improve its products.

To run DocChat with other limits, change the `docchat.limits` and `docchat.visitor` settings in `backend/src/main/resources/application.properties`. Set `AI_ENABLED=false` to pause everything that calls Gemini.

## Accuracy

We asked 20 questions with known answers about four small, made-up documents: two PDFs, a photo and a PDF with a scanned page. Measured on 25 December 2026 with `gemini-3.5-flash-lite`, one run each.

| | Agent (default) | Fixed search |
|---|---|---|
| Right answers | 20 of 20 | 20 of 20 |
| Right page cited | 16 of 16 | 16 of 16 |
| Typical time for a full answer (median) | 5.9 s | 1.9 s |
| Slowest answer | 12.9 s | 5.8 s |

Four of the questions have no answer in the documents, and both versions said so each time.

- **What this does not show:** the documents are short and clear, so the test is too easy to say which version is more accurate. Real phone photos are not measured.
- **A corrected rule:** the scoring first marked "one-year warranty" as wrong, because it expected "one year". The rule was fixed and the saved answers were scored again.
- **Waiting:** seven answers were first refused by DocChat's own limit per minute and asked again. The times leave out that waiting.

### A harder test: a long document with similar pages

14 questions about a made-up 20-page manual with 20 similar machines. Only the top of each page names the machine. One run each on 25 December 2026, with the same model.

| | Right | Wrongly said "not found" | Found the page but did not name the machine | Wrong fact |
|---|---|---|---|---|
| Fixed search, 5 chunks of 500 tokens | 6 | 6 | 2 | 0 |
| Agent, 5 chunks of 500 tokens | 8 | 5 | 1 | 0 |
| Fixed search, 10 chunks of 250 tokens | 6 | 1 | 3 | 4 |
| Agent, 10 chunks of 250 tokens | 6 | 5 | 2 | 1 |
| **Fixed search, 500 tokens, page title in every chunk** | **13** | 1 | 0 | 0 |
| **Agent, 500 tokens, page title in every chunk (default)** | **14** | 0 | 0 | 0 |

Two of the 14 questions have no answer in the manual. Saying so counts as right.

**What went wrong at first:** when a page was cut into chunks, the lower chunks no longer said what the page was about. Smaller chunks did not help and led to wrong facts. DocChat now repeats the page's title in every chunk, which raised the fixed search from 6 to 13 of 14 and the agent from 8 to 14.

**What to keep in mind:** the titles were added because of this test and checked with the same questions, and every page of this manual starts with a clear title. Expect less from documents without titles.

**Known weakness:** a search for an exact code, such as a part number, can still miss, because embeddings compare meaning and not spelling. The fixed search missed one. The agent found it by searching for the code alone, but one run does not show that it always will.

The questions, documents and answers are in `evaluation/`. With the backend running, `node evaluation/run.mjs my-run` repeats the test. It asks 22 questions, so raise `docchat.visitor.questions-per-day` first.

## Run the backend

Needs Java 21, Maven, a free [Gemini API key](https://aistudio.google.com) and a Postgres database with pgvector, such as [Neon](https://neon.com). Copy `backend/.env.example` to `backend/.env` and fill it in. The tables are created when the app starts.

```bash
cd backend
mvn spring-boot:run
```

Then open <http://localhost:8080/api/status>.

The model chooses its own steps: list the documents, search them, or read one in full. Set `CHAT_AGENT=false` for a single search per question, which makes one model call instead of two or more.

| Endpoint | Purpose |
|---|---|
| `POST /api/chat` | Takes `{"message": "...", "documentIds": []}` and answers from the session's documents. Streams server-sent events: `tool` for each step the model takes, `token` events, `sources` with file and page, then `done`; or `error` |
| `POST /api/documents/{id}/summary` | Streams a summary of one document, with the same events |
| `GET /api/messages` | Returns the session's conversation |
| `DELETE /api/messages` | Deletes the conversation, to start a new chat |
| `POST /api/documents` | Uploads a PDF, DOCX, text, JPEG, PNG or WebP file as the form field `file`, up to 10 MB and 50 pages, of which 10 can be scanned. Indexing continues in the background |
| `GET /api/documents` | Lists this session's documents and their status |
| `DELETE /api/documents/{id}` | Deletes a document, its search index and the passages quoted from it |
| `POST /api/search` | Takes `{"query": "..."}` and returns the closest passages with file, page and score |

Every endpoint except `/api/status` needs an `X-Session-Id` header containing a random UUID. Each session sees only its own documents and messages.

The build plan is in [docs/plan](docs/plan/README.md).

## Run the frontend

Needs Node 24 or later. Start the backend first; the development server forwards `/api` to it.

```bash
cd frontend
npm ci
npm start
```

Then open <http://localhost:4200>.

## Test

```bash
cd backend
mvn verify
```

```bash
cd frontend
npx ng test --watch=false
```
