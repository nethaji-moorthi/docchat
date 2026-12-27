# DocChat

Upload a document, ask questions about it, and see the page each answer came from.

**[Try DocChat](https://nethaji-moorthi.github.io/docchat/)** or **[watch the 2-minute demo](https://nethaji-moorthi.github.io/docchat/docchat-demo.mp4)** ([captions as text](docs/demo-script.md)). The free server sleeps when nobody uses it, so the first visit can take about two minutes. It is not offered in the EEA, Switzerland or the UK ([why](#who-can-use-it)).

![DocChat compares the refund times of two shops. It shows the searches it made, the answer, and links to the page of each source.](docs/images/photo-and-scan.png)

Built with Java 21, Spring Boot, Spring AI, Gemini, Postgres with pgvector, and Angular.

- **Every answer shows its source.** The page number comes from the database, not from the model, so it cannot be made up.
- **It reads photos and scans** as well as PDF, Word and text files.
- **It says when it does not know.** If the documents do not contain the answer, it is told to say so instead of guessing.
- **It is measured.** 20 of 20 right on short documents, and 14 of 14 on a long one, up from 8 after a fix. These are small tests with made-up documents. [See all results](evaluation/README.md).

## How it works

A model such as Gemini has not read your file. DocChat finds the passages that fit the question and sends them along. This is called retrieval-augmented generation, or RAG.

**When you upload a file**

```mermaid
flowchart TD
    A[PDF, Word, text or photo] --> B[Extract the text of each page]
    B --> C[Cut it into chunks, each with the page title]
    C --> D[Gemini turns each chunk into an embedding]
    D --> E[(Postgres with pgvector)]
```

An embedding is a list of numbers that represents meaning. Texts with similar meanings have similar numbers, so a question about "money back" finds a passage about an amount that is "credited". Gemini also reads the text of photos and scanned pages.

**When you ask a question**

```mermaid
flowchart TD
    Q[Question] --> M{Gemini chooses a step}
    M -->|list, search or read, up to 4 times| T[Your documents in Postgres]
    T --> M
    M -->|enough found| W[Answer with source numbers]
    W --> J[Java adds file and page]
    J --> P[Angular page]
```

Because the model picks its own steps, DocChat is an *agent*. It can search again with other words, list what you uploaded or read a whole file, which one fixed search cannot.

**A source opened from an answer, and DocChat on a phone**

<p>
  <img src="docs/images/answer-with-source.png" width="560" alt="The passage from page 3 of the handbook that the answer is based on">
  <img src="docs/images/phone.png" width="220" alt="DocChat on a phone, with a question, the search it made, the answer and its source">
</p>

## Decisions and trade-offs

| Decision | Gain | Price |
|---|---|---|
| Send the best passages, not the whole file | Exact sources, several files at once, fewer tokens | A passage that the search misses is missing from the answer |
| pgvector inside Postgres, not a separate vector database | One database, and a file is deleted together with its search index | Less suited to many millions of passages |
| An agent, not one fixed search | Searches again with other words, lists files, reads one in full | About three times slower on short documents, and at least two model calls |
| Java looks up the page numbers | The model cannot invent a page | It can still cite the wrong passage |
| Visitors are separated in the search itself, on the server | A trick in a document cannot reach other visitors' files | Every search has to carry the filter |
| Free hosting and the free Gemini tier | Costs nothing | Slow first visit, daily limits, not offered everywhere |

## What went wrong, and how it was found

- **Lost page titles.** On a long manual, only 8 of 14 answers were right. Lower chunks said "this machine" without naming it. Repeating the page title in every chunk brought it to 14 of 14. Smaller chunks, the obvious idea, had made it worse.
- **Visitors crowding each other out.** The vector index finds the closest passages first and filters by visitor afterwards. With 2,000 passages from somebody else, a visitor's own search found 0 of 3. With pgvector's `iterative_scan` it found all 3.
- **An endless wait.** When Gemini stalled, the time limit did not work, because the "reactive" call was blocking the request thread. It now runs on a separate thread.
- **Saying "not found" without looking.** The agent sometimes answered before searching. It now has to search first.

## What a production version would need

Login, the paid Gemini tier with its data terms, a job queue that survives a restart, storage for the original files, keyword search beside the search by meaning, and monitoring.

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

## License

[MIT](LICENSE)
