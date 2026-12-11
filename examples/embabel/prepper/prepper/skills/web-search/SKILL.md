---
name: web-search
description: "Searches the web through the Brave Search API and returns titled, linked results. Use when a question needs recent news, current facts, or anything a model should not answer from memory. Do NOT use for encyclopedia facts (use wikipedia) or professional profiles (use linkedin)."
license: Apache-2.0
compatibility: "Requires node and network access. The in-JVM GraalJS script engine denies network, so the script refuses there."
metadata:
  author: embabel-smith
  version: "1.0.0"
---

# Web search

Recent news and current facts are exactly what a model should not answer from
memory. This skill does not guess them: it runs a script against the Brave
Search API and quotes what the script printed.

## What this skill needs from the host

The script needs three things, and without them it refuses rather than guessing:

- A script engine that executes it — `embabel-smith.tools.scripts.engine=process` is
  the selection that runs scripts as a spawned `node`. The in-JVM GraalJS
  engine denies network, so the script refuses there with a named reason.
- Network access from the host the script runs in.
- `BRAVE_API_KEY` in the script environment. The key is read from the
  environment only — never from an argument, so it never enters the model's
  context — and the runtime's process engine withholds host variables outside
  its allowlist, so a deployment that wants live search must supply the key.

## Workflow

1. Call the script tool this skill carries — the one built from
   `scripts/search.js` — with the query as its argument. Add `--count=<n>`
   (1–10) to ask for more or fewer results.
2. Quote the results the script printed: title, url, description. Do not
   restate them from memory, and do not invent a result the script did not
   print.
3. If the script exits non-zero, report its message as the reason the search
   did not run — a missing key, no network, or an API error are facts to
   record, not reasons to answer from memory instead.

## What the script reports

`query`, `count`, and the results in the order the API returned them, each a
`title`, a `url`, and a `description` truncated to 500 characters. No hits is
a valid answer: `count: 0` with an empty results list.

## Rules the script enforces

- Exit 2: no query given, or no `BRAVE_API_KEY` in the environment.
- Exit 3: the host has no `fetch`, or the API could not be reached.
- Exit 4: the API answered with an error status or a body that is not JSON.
