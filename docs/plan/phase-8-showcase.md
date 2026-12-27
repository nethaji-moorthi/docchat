# Phase 8: Showcase

**Status:** done on 2026-12-27. [Back to the plan](README.md)

**Goal:** somebody with two minutes understands what DocChat does, how it works and how well, even if the live site is asleep or not offered in their region.

```text
portfolio card -> README (what, how, how well) -> recording -> live site -> code
```

**Concept:** many AI demos show one good answer. What makes this one different is that its quality is *measured*, its limits are *stated*, and the mistakes on the way are *explained*. The showcase puts those first.

## Decisions to review

| Decision | Why |
|---|---|
| Draw the diagrams as text, with Mermaid | GitHub shows them as pictures, and they change with the code. No image editor is needed |
| Take the screenshots from the live site with the sample handbook | They show the real product and nothing private |
| You record the demo, with a script to follow | Your voice shows that you understand the project. A silent recording with captions is the alternative |
| Show the recording where DocChat is not offered | A visitor from London now sees only an explanation. The plan for Phase 7 promised them a recording |
| Keep the README short at the top, with details further down | A recruiter reads the first screen, an engineer reads the rest |

## Step 1: README
- [x] Put this order at the top: one sentence, live link, screenshot, recording, and what makes it different
- [x] Draw two diagrams: what happens to an uploaded file, and what happens to a question
- [x] Add "Decisions and trade-offs", for example:
  - passages with page numbers instead of the whole file
  - Postgres with pgvector instead of a separate vector database
  - an agent, although it is slower than one fixed search
  - our code looks up the page number, so the model cannot invent one
- [x] Add "What went wrong and how it was found": lost page titles, the endless wait, visitors crowding each other out in the search
- [x] Add "What a production version would need": login, the paid Gemini tier, a job queue that survives a restart, monitoring
- [x] Move the setup instructions below all of this

The recording joins the top of the README in Step 3. The full accuracy tables moved to `evaluation/README.md`.

**Done when:** the first screen of the README explains the project without scrolling.

## Step 2: Screenshots
- [x] An answer with its source passage open
- [x] An answer to a photo or a scanned page, with the agent's steps
- [x] The phone view
- [x] Save them small, under 200 kB each, with a text description for screen readers

**Done when:** the pictures load quickly and are readable on GitHub in light and dark mode.

## Step 3: Recording of 90 seconds
- [x] Write the script, with the time for each scene:

| Time | Scene |
|---|---|
| 0:00 | What DocChat is for, in one sentence |
| 0:10 | Upload the sample handbook |
| 0:20 | "How long until I get my money back?" The document never says "money back" |
| 0:35 | Click the source and show the passage on page 3 |
| 0:45 | A scanned page, and the steps the agent takes |
| 1:00 | "What is the capital of France?" It says that the documents do not answer this |
| 1:10 | The accuracy table, and the jump from 8 to 14 of 14 |
| 1:25 | Where to find the code |

- [x] You record it, for example with the Xbox Game Bar of Windows (**Win+G**)
- [x] Check that no other window, notification, email address or key is visible: the first seconds with bookmarks and the browser bar are cut from the public copy
- [x] Add captions and a transcript, because the recording has no sound
- [x] Link it in the README. The video is part of the page: `frontend/public/docchat-demo.mp4`, 2 minutes, 2 MB

**Done when:** the recording makes sense without sound.

## Step 4: Page for visitors who cannot use DocChat
- [x] Link the recording and the code in the "not offered in your region" notice
- [x] Update the test for that notice
- [x] Publish the page again, after approval: live since 2026-12-27, and the video plays for a London time zone

**Done when:** a visitor with a London time zone can watch the recording.

## Step 5: Portfolio site
This is a separate repository, with its own commit and push.

- [x] Add a DocChat card in the Projects section, in the existing style, with links to the live site and the code
- [x] Add the link to the recording: live since 2026-12-27
- [x] Change the heading "Featured Project" to "Featured Projects"
- [x] Add Spring AI and RAG to the skills
- [x] Check it at phone, tablet and desktop widths: nothing cut off from 320 to 1920 px
- [x] Commit and push, each after approval: live since 2026-12-25

**Done when:** the card is live, and every link on it works.

## Step 6: GitHub page of the project
- [x] You add the live address and topics such as `spring-ai`, `rag`, `pgvector` and `angular` beside the description
- [x] You decide on a license: MIT, chosen 2026-12-27
- [x] You pin the repository on your GitHub profile

**Done when:** the project explains itself from your GitHub profile.

## Risks

- **The recording gets old** when the page changes. It is short, so it can be repeated.
- **Scores can sound bigger than they are.** Every place that shows "14 of 14" also says that it is a small test with made-up documents.
- **More visitors share the same free allowance.** If it runs out, the page says so, and the recording still works.
