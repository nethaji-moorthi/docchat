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

| Endpoint | Purpose |
|---|---|
| `POST /api/chat` | Takes `{"message": "..."}` and streams the answer as server-sent events: `token` events, then `done` or `error` |
| `POST /api/documents` | Uploads a PDF, DOCX or text file as the form field `file`, up to 10 MB and 50 pages. Indexing continues in the background |
| `GET /api/documents` | Lists this session's documents and their status |
| `POST /api/search` | Takes `{"query": "..."}` and returns the closest passages with file, page and score |

The document and search endpoints need an `X-Session-Id` header containing a random UUID. Each session sees only its own documents.

The build plan is in [docs/plan](docs/plan/README.md).

## Test

```bash
cd backend
mvn verify
```
