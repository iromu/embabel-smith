---
name: linkedin
description: "Reads a LinkedIn profile page and returns the person or organisation it describes. Use when a question is about someone's professional background — current role, employer, career history — and a profile page is the source. Do NOT use for recent news (use web-search) or encyclopedia facts (use wikipedia)."
license: Apache-2.0
compatibility: "Requires node and network access. The in-JVM GraalJS script engine denies network, so the script refuses there. Gated content needs the operator's LINKEDIN_COOKIE."
metadata:
  author: embabel-smith
  version: "1.0.0"
---

# LinkedIn

LinkedIn publishes no public read API. The upstream meeting-prep agent reached
LinkedIn through an MCP server that drove a browser with the operator's
session; this skill is the page-reading remnant of that: it fetches the profile
page the way a browser would and reports what the page itself carries.

## What this skill needs from the host

- A script engine that executes the script —
  `embabel-smith.tools.scripts.engine=process` is the selection that runs scripts as a
  spawned `node`. The in-JVM GraalJS engine denies network, so the script
  refuses there with a named reason.
- Network access from the host the script runs in.
- Optionally, `LINKEDIN_COOKIE` in the script environment — the operator's
  `li_at` session value. Without it the script reads the page as a logged-out
  visitor, and LinkedIn gates most profile content behind a session. The cookie
  is read from the environment only, never from an argument, so it never
  enters the model's context, and the runtime's process engine withholds host
  variables outside its allowlist, so a deployment that wants gated reads must
  supply it.

## Workflow

1. Call the script tool this skill carries — the one built from
   `scripts/profile.js` — with the profile slug (`jane-doe`) or a full profile
   url as its argument.
2. Quote what the script printed: the JSON-LD description of the person or
   organisation when the page embeds one, else the page `title` and
   `description`. Do not add professional history the script did not print.
3. If the script exits non-zero, report its message as the reason the lookup
   did not run — a blocked page is a fact to record, not a reason to invent a
   profile.

## What the script reports

`url`, the HTTP `status`, `authenticated` (whether a session cookie was set),
`jsonLd` — the first embedded JSON-LD block describing a `Person` or an
`Organization`, or `null` — the page `title` and `description`, and the `note`
that says what the page can and cannot carry.

## Rules the script enforces

- Exit 2: no profile url or slug given.
- Exit 3: the host has no `fetch`, or LinkedIn could not be reached.
- Exit 4: LinkedIn answered with an error status — 403 or 999 means the
  request was blocked, which a session cookie often fixes.
