# Phase 1: First AI call

**Status:** done. [Back to the plan](README.md)

**Goal:** `POST /api/chat` streams a Gemini answer through Spring AI.

## Steps

- [x] Add Spring AI and the streaming endpoint
- [x] Read the key from `backend/.env`, which Git ignores
- [x] Start without a key, with chat returning 503
- [x] Test with a real key
- [x] Show a clear message for usage limits, overload and stalled calls
- [x] Commit, push, and check GitHub Actions and the live site

## What the real test found

| Problem | Fix |
|---|---|
| A blank key stopped the app from starting | Our own Gemini client bean handles a blank key |
| The client was created before `@Value` was resolved, so it sent the placeholder text as the key | Read the key from `Environment` |
| The Gemini client blocks the request thread, so the time limit had no effect | Run the call on a worker thread with `subscribeOn` |

**Still open:** `gemini-3.8-flash` was overloaded during testing, so real answers have only been seen from `gemini-3.5-flash-lite`.

## Concepts

- **System and user prompt:** standing instructions, and the visitor's question.
- **Token:** a small piece of text that a model reads or writes. Usage limits count them.
- **Streaming:** the answer is sent in pieces as it is written.
- **No memory:** each call is independent, so earlier messages must be sent again.
