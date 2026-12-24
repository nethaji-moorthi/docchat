# DocChat

Upload a document and ask questions about it. Work in progress.

Planned stack: Java 21, Spring Boot, Spring AI, Gemini, Postgres with pgvector, and Angular.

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
