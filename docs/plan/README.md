# DocChat plan

Visitors upload documents, then ask questions or request a summary. Answers come from the uploaded files and cite the page.

An AI model has not read the visitor's file, so the app finds the relevant passages and sends them with the question. This is called **RAG** (retrieval-augmented generation).

```text
UPLOAD   file -> extract text -> split into chunks -> embedding per chunk -> save in Postgres
ASK      question -> embedding -> find the closest chunks -> chunks + question to Gemini -> answer + page numbers
```

## Progress

| Phase | Result | Status |
|---|---|---|
| 0. Hosting test | A small app is live on Render | Done |
| [1. First AI call](phase-1-first-ai-call.md) | `POST /api/chat` streams a Gemini answer | Done |
| [2. Upload and index](phase-2-upload-and-index.md) | Documents can be searched by meaning | Built, in review |
| 3. Answers with sources | Answers cite file and page | Planned |
| 4. Angular UI | Upload, chat and sources in the browser | Planned |
| 5. Images and agent behaviour | Scanned files work; the model can choose tools | Planned |
| 6. Safe to publish | Usage limits, deletion and privacy | Planned |
| 7. Measure and deploy | Tested accuracy, full public site | Planned |
| 8. Showcase | README, screenshots and recording | Planned |

Each phase gets its own step-by-step file before work on it starts.

## Technology

| Part | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.2, Spring AI 2.1 |
| Frontend | Angular 22 |
| Chat model | `gemini-3.8-flash`, with `gemini-3.5-flash-lite` as a config switch |
| Embeddings | `gemini-embedding-001`, 768 dimensions |
| Database | Neon Postgres with pgvector |
| Hosting | Render (backend), GitHub Pages (frontend) |
| CI | GitHub Actions |

## Later phases

### Phase 3: Answers with sources
1. Send the closest chunks with the question, limited to the visitor's session and chosen documents.
2. Cite file and page, and say so when the answer is not in the document.
3. Summarise from the full text, because a few chunks would miss most of the document.
4. Add the `message` table and resend recent messages, so follow-up questions work.

*Learn:* grounding, hallucination, why RAG and summarising differ.

### Phase 4: Angular UI
1. Create the app, with a random session ID per browser.
2. Build drag-and-drop upload and a document list with status.
3. Build streaming chat with clickable sources and a "Summarize" button.
4. Add a sample document, "Waking the server" and error states, and a mobile layout.

### Phase 5: Images and agent behaviour
1. Transcribe images and scanned PDFs with Gemini, then index the text as usual.
2. Give the model three tools: `listDocuments`, `searchDocuments` and `summarizeDocument`.
3. Show which tools were used.

*Learn:* tool calling, and how an agent differs from a RAG chatbot.

### Phase 6: Safe to publish
1. Limit files per session, and requests per IP address and per day.
2. Treat document text as data, so instructions hidden in a file cannot expose other sessions.
3. Add a delete button and automatic deletion after 24 hours.
4. Allow browser calls only from the DocChat site.
5. Only then add the Gemini key to the public server.

### Phase 7: Measure and deploy
1. Write about 20 questions with known answers, including some with no answer.
2. Record how often the right page is found and the answer is correct.
3. Set up the production database, then deploy the backend and frontend.
4. Check that a 50-page PDF processes within 512 MB of memory.

### Phase 8: Showcase
1. Add an architecture diagram, screenshots, test results and trade-offs to the README.
2. Record a 90-second demo.
3. Add DocChat to the portfolio site.

## Rules for every phase

- Keys and connection strings are never printed or committed.
- The public server gets no Gemini key until the Phase 6 limits exist.
- Every commit, push and deployment is approved first.
- Test with sample files only, never confidential documents: free-tier Gemini content can be used to improve Google's products.
