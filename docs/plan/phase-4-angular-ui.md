# Phase 4: Angular UI

**Status:** built and tested on a PC; GitHub Actions still to do. [Back to the plan](README.md)

**Goal:** a visitor opens one page, uploads a file, asks questions, and clicks a source to see the passage the answer came from. It works on a phone too.

```text
+--------------------------+----------------------------------------------+
| DocChat                  |  How long until I get my money back?         |
| [ Drop a file here ]     |                                  [New chat]  |
| [ Try the sample ]       |  The amount is credited within 14 days [1]   |
|                          |  Sources: 1. handbook.pdf, page 3            |
| [x] handbook.pdf  Ready  |                                              |
|     Summarize  Delete    |                                              |
| [x] notes.txt     Ready  |  [ Ask about your documents...      ] [Send] |
+--------------------------+----------------------------------------------+
```

On a phone, the documents move above the chat.

## Decisions to review

| Decision | Why |
|---|---|
| Angular 22 inside `frontend/`, used through `npx` | The global Angular CLI stays as it is for other projects |
| One page, with signals and no state library | There are only two things to track: documents and messages |
| Plain CSS, no component library | Smaller download, and a design of our own to show |
| Read the stream with `fetch`, not `EventSource` | `EventSource` can only send GET requests without headers. Ours needs POST and a session header |
| Show the model's text through Angular templates, never as raw HTML | A file could trick the model into writing HTML. Templates display it as plain text |
| Clicking a source shows the passage, not the original file | We do not keep uploaded files, only their text. This is simpler and more private |

## Step 1: Create the app
- [x] Create the branch `phase-4-ui` from `phase-3-answers`
- [x] Create the Angular 22 app in `frontend/`, with strict type checks
- [x] Forward `/api` to the local backend during development, so no cross-site settings are needed yet

**Done when:** the page opens at `http://localhost:4200` and shows the backend's status.

## Step 2: Connect to the backend
- [x] Create a random session ID, keep it in the browser, and send it with every request
- [x] Write typed services for documents and chat
- [x] Write the stream reader for `token`, `sources`, `done` and `error` events

**Done when:** tests show that events split across network packets are still read correctly.

**Concept:** network packets do not match events. One packet may hold three events, or half of one, or half of a character such as "é". The reader keeps the unfinished part until the rest arrives.

## Step 3: Upload documents
- [x] Drag and drop, plus a normal file button that works with a keyboard and on a phone
- [x] Check the size and type before sending, and show the server's message if it refuses
- [x] List documents with their status, checking every 2 seconds only while something is processing
- [x] Choose which documents to search with checkboxes
- [x] Show a warning beside the upload area: do not upload confidential files

**Done when:** a file goes from Processing to Ready on screen, and a bad file shows a clear reason.

## Step 4: Chat
- [x] Show the answer as it streams, with a Stop button
- [x] Show paragraphs, bullets and bold text
- [x] Turn `[1]` into a button, and list the sources under the answer
- [x] Open the full passage with its file and page when a source is clicked. The backend used to send only the first 200 characters, and now sends the full passage
- [x] Load the earlier conversation after a page refresh
- [x] Add a Summarize button to each ready document

**Done when:** the refund question streams in, and clicking its source shows the passage from page 3.

**Concept:** showing sources lets people check the answer. That matters because grounding reduces wrong answers but does not remove them.

## Step 5: First visit and problems
- [x] Add "Try the sample": a short, made-up handbook, with three suggested questions
- [x] Show "Waking the server" with a progress message while the free server starts, which takes about a minute or more
- [x] Show clear messages for the usage limit, a busy model, a lost connection and a server without a key, each with a way to retry

**Done when:** a visitor with no file of their own can get an answer in two clicks.

## Step 6: Phone and accessibility
- [x] Check layouts at phone, tablet and desktop widths
- [x] Reach every control with the keyboard, with visible focus
- [x] Measure colour contrast: at least 5.6 to 1 for text in light and dark mode, above the usual minimum of 4.5
- [ ] Try a real screen reader
- [x] Announce finished answers to screen readers, not every piece of text
- [x] Support light and dark mode

**Done when:** the whole flow works at 360 pixels wide, and with only a keyboard.

## Step 7: Test everything
- [x] Automated tests for the stream reader, text display, upload checks and chat states, with a fake backend
- [x] A test showing that HTML in an answer appears as plain text
- [x] A GitHub Actions workflow that tests and builds the frontend
- [x] A live test in the browser with real Gemini: upload, ask, follow up, open a source, summarise, refresh

- [ ] See the tests pass in GitHub Actions

**Done when:** all tests pass on the PC and in GitHub Actions.

## Step 8: Changes after the first review
- [x] Show citations as blue underlined links instead of yellow buttons, numbered 1, 2, 3 in reading order within each answer
- [x] Add **New chat**, which deletes the conversation in the browser and on the server, and keeps the documents
- [x] Add **Delete** to each document, which also removes its search index and the passages quoted from it
- [x] Ask for confirmation before both
- [x] Show the warning about confidential files in a red box with a warning sign
- [x] Support more window sizes and older browsers: large screens, phones on their side, larger touch targets, and styles without the newest CSS features
- [x] Update the tests: 29 for the frontend and 26 for the backend
- [ ] Check in Firefox and Safari

**Done when:** all six changes work in a real browser and every test passes.

**Concept:** the model cites passages by their position in the search results, so an answer may say [4] and then [1]. The page numbers them again for the reader, while the link still opens the right passage.

**Concept:** deleting a document must also delete its *copies*: the extracted text, the chunks with their embeddings, and the passages quoted in saved answers. All of it goes in one database transaction. The wording of earlier answers stays until the visitor starts a new chat.

## Step 9: Review and save
- [x] Check that no key or connection string is in the changes
- [x] Update the README with how to run the frontend
- [ ] Commit and push, each after approval

## What testing found

| Finding | What we did |
|---|---|
| On a phone, a summary started out of sight and grew below the screen | The chat has a steady height, and the page scrolls to it |
| The code formatter added spaces inside text, such as "Ready , 5 pages" | The text is built in code, and tests check exact spacing in answers |

Checked in a real browser with real Gemini: the "Waking the server" message, the sample, a refused file, an answer with its source, a follow-up, a summary and a page refresh. The page was checked in Microsoft Edge at eight sizes, from 320 x 568 to 1920 x 1080 and including a phone on its side, and in dark mode. Nothing was cut off. It downloads about 48 kB.

Error messages, Stop and retry were tested only with a fake backend.

## Not in this phase

- Publishing the page: Phase 7
- Automatic deletion and usage limits: Phase 6
- Images and scanned files: Phase 5

## Risks

- Angular builds need a lot of memory for a small PC. The backend and frontend can run together for a live test, but tests and builds run one at a time.
- If the PC cannot run both, the live test uses the built page instead of the development server.
