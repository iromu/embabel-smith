---
name: wikipedia
description: "Searches Wikipedia and returns the hits plus the top hit's summary, through the public Wikipedia API. Use when a question is about an established fact — a person, an organisation, a place, a concept — that an encyclopedia article covers. Do NOT use for recent news (use web-search) or professional profiles (use linkedin)."
license: Apache-2.0
compatibility: "Requires node and network access. The in-JVM GraalJS script engine denies network, so the script refuses there."
metadata:
  author: embabel-smith
  version: "1.0.0"
---

# Wikipedia

Encyclopedia facts are what Wikipedia is for. This skill does not recite them
from memory: it runs a script against the public Wikipedia API and quotes what
the script printed. No credential is needed — the API is public.

## What this skill needs from the host

The script needs a script engine that executes it —
`embabel-smith.tools.scripts.engine=process` is the selection that runs scripts as a
spawned `node` — and network access from the host it runs in. The in-JVM
GraalJS engine denies network, so the script refuses there with a named
reason. Nothing else: no key, no account.

## Workflow

1. Call the script tool this skill carries — the one built from
   `scripts/lookup.js` — with the query as its argument. Add `--limit=<n>`
   (1–10) to ask for more or fewer search hits.
2. Quote what the script printed: the search hits, and the summary of the top
   hit when the API returned one. Do not add facts the script did not print.
3. If the script exits non-zero, report its message as the reason the lookup
   did not run. An unreachable API is a fact to record, not a reason to
   answer from memory instead.

## What the script reports

`query`, `results` — each hit a `title`, a tag-stripped `snippet` truncated to
300 characters, and the article `url` — and `summary`: the top hit's `title`,
its `extract` truncated to 2000 characters, and its page `url`, or `null` when
the search found nothing or the summary call failed. The search results stand
on their own; a missing summary is noted, not fatal.

## Rules the script enforces

- Exit 2: no query given.
- Exit 3: the host has no `fetch`, or Wikipedia could not be reached.
- Exit 4: Wikipedia answered with an error status or a body that is not JSON.
