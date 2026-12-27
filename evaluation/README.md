# How accurate is DocChat?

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

## A harder test: a long document with similar pages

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

The questions, documents and answers are in this folder. With the backend running, `node evaluation/run.mjs my-run` repeats the test. It asks 22 questions, so raise `docchat.visitor.questions-per-day` first.

[Back to DocChat](../README.md)
