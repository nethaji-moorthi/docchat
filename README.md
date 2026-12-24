# DocChat

Upload a document and ask questions about it. Work in progress.

Planned stack: Java 21, Spring Boot, Spring AI, Gemini, Postgres with pgvector, and Angular.

## Run the backend

Needs Java 21, Maven and a free [Gemini API key](https://aistudio.google.com). Copy `backend/.env.example` to `backend/.env` and add your key.

```bash
cd backend
mvn spring-boot:run
```

Then open <http://localhost:8080/api/status>.

`POST /api/chat` takes `{"message": "..."}` and streams the answer as server-sent events: `token` events, then `done` or `error`.

## Test

```bash
cd backend
mvn verify
```
