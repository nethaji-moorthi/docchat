# DocChat

Upload a document and ask questions about it. Work in progress.

Planned stack: Java 21, Spring Boot, Spring AI, Gemini, Postgres with pgvector, and Angular.

## Run the backend

Needs Java 21 and Maven.

```bash
cd backend
mvn spring-boot:run
```

Then open <http://localhost:8080/api/status>.

## Test

```bash
cd backend
mvn verify
```
