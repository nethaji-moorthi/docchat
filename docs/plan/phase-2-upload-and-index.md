# Phase 2: Upload and index

**Status:** done and live since 2026-12-25. [Back to the plan](README.md)

**Goal:** upload a PDF, DOCX or TXT and find the right passage by meaning, even when the wording differs. Written answers come in Phase 3.

```text
upload -> check -> save row (PROCESSING) -> reply 202
                     background: extract text -> chunk -> embed -> store -> READY or FAILED
```

## Step 1: Create a Git branch
- [x] Create `phase-2-upload` and leave `main` alone. Render deploys `main` and has no database settings yet, so this code would not start there.

**Done when:** the new branch is checked out.

## Step 2: Create a development database
- [x] Exempt `dev` from the 7-day expiry in `neon.ts`
- [x] Create the Neon branch `dev`, with a second database, `docchat_test`, for tests
- [x] Switch the local settings from production to `dev`

**Done when:** the local settings name `dev`, checked before any SQL runs.

## Step 3: Connect Spring Boot
- [x] Add the JDBC, Flyway, PostgreSQL and pgvector dependencies
- [x] Put `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` in `backend/.env`, with blank entries in `.env.example`
- [x] Use a small connection pool that empties when idle, so Neon can sleep

**Done when:** the app starts and connects to `dev`.

## Step 4: Create the tables
- [x] Write the Flyway migration `V1__documents.sql`:
  - the `vector` extension
  - `document`: session, file name, type, size, status, error, page count, extracted text, created time
  - `vector_store`: text, metadata and a 768-number embedding, with an HNSW index

**Done when:** the tables exist in `dev` and `docchat_test`, and production has none.

**Concept:** an *embedding* is a list of numbers that represents meaning. An *HNSW index* finds the closest ones quickly without comparing every row.

## Step 5: Accept uploads
- [x] `POST /api/documents` returns 202 with an ID and the status `PROCESSING`
- [x] `GET /api/documents` lists this session's documents
- [x] Require an `X-Session-Id` header and filter every query by it
- [x] Refuse files over 10 MB, and check the type from the content, not the file name
- [x] Mark a PDF over 50 pages as `FAILED` with the reason, because counting pages means opening the file

**Done when:** a valid file is accepted, and a renamed `.exe` is refused.

## Step 6: Extract text and split it
- [x] Read PDFs page by page, so each chunk keeps its page number
- [x] Read DOCX and TXT with Tika, without page numbers
- [x] Split into chunks of about 500 tokens with a 50-token overlap
- [x] Compare chunk sizes on a longer document. Done in [Phase 7](phase-7-measure-and-deploy.md) with a made-up manual, not a real one: 500 tokens stays

**Done when:** a test shows that chunks keep the right page number.

**Concept:** large chunks blur several topics together, and small ones lose context. *Overlap* keeps a sentence at the boundary from being cut off from its meaning.

## Step 7: Create embeddings and store them
- [x] Set up `gemini-embedding-001`, and check that the app still starts with a blank key
- [x] Process one file at a time in the background, then mark it `READY`
- [x] Give a clear `FAILED` reason for scanned PDFs, password-protected files and Gemini limits
- [x] Leave no chunks behind after a failure, and mark files interrupted by a restart as `FAILED`

**Done when:** a real PDF reaches `READY`.

## Step 8: Search by meaning
- [x] `POST /api/search` returns the closest chunks with file, page and score

**Done when:** a question worded differently from the document finds the right page.

**Concept:** *cosine similarity* measures how closely two embeddings point in the same direction, and so how close their meanings are.

## Step 9: Test everything
- [x] Automated tests with a fake embedding model and a real Postgres, including one proving that **session A cannot list or find session B's document**
- [x] Add a temporary pgvector database to GitHub Actions, so no database secret is needed there
- [x] See the workflow pass on GitHub
- [x] A live test with a sample PDF, DOCX and TXT

**Done when:** all tests pass locally and in GitHub Actions.

## Step 10: Review and save
- [x] Check that no key or connection string is in the logs or changes
- [x] Commit and push the branch, each after approval
- [x] Do not merge into `main` until the production database is set up on Render

## What testing found

| Finding | What we did |
|---|---|
| The vector index applies the session filter after searching. With 2,000 closer chunks from another session, search found 0 of the visitor's 3 | Turned on pgvector's `iterative_scan`, which found all 3 |
| Starting the whole app in every test class was slow on a small PC | Only two test classes start it now |

Live search results with real embeddings:

| Question | Best match | Score |
|---|---|---|
| How long until I get my money back? | Handbook, page 3: refunds | 0.594 |
| How many vacation days do workers get? | Staff policy: 24 days of annual leave | 0.633 |
| Which city is getting a bigger store? | Notes: the Chennai shop moves | 0.638 |
| What is the capital of France? | Nothing relevant, but still returned text | 0.446 |

The last row matters for Phase 3: search always returns the closest chunks, even when none of them answers the question. The model must be told to say so.

## Risks

- A long document may reach Gemini's free limit. It will show `FAILED` with the reason and can be uploaded again later.
- PDF and Word reading use extra memory. The 512 MB hosting limit is tested in Phase 7.
