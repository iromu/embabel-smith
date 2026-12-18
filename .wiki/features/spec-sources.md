---
title: "Spec sources (file: and git:)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/SpecSource.java"
  - "modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/FolderSpecSource.java"
  - "modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/GitSpecSource.java"
  - "modules/spec/spec-sources/src/main/java/org/iromu/embabel/smith/specsource/PackContentHasher.java"
  - "modules/spec/spec-sources/src/test/java/org/iromu/embabel/smith/specsource/FolderSpecSourceTest.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/lifecycle/SpecContentHash.java"
  - "modules/spec/spec-sources/README.md"
updated_at: "2026-12-18"
---

# Spec sources (file: and git:)

`modules/spec/spec-sources` is how the product names a *library* of agent specs. Both the
runtime (which reads packs to run) and the builder (which publishes packs) speak this one grammar,
so a `file:` or `git:` URI is the single unit of "where do specs come from / go to". It is a
plain, framework-free module — no Embabel, no Spring — fully offline-testable.

## URI grammar

```
file:<absolute-or-relative-path>
git:<local-path-or-remote-url>[#<ref>]
```

- **`file:`** — the path is a library: each immediate subdirectory holding a `manifest.yml` is a
  pack candidate. Deeper nesting is not scanned. `folder:` is accepted as an alias.
  `FolderSpecSource` scans in place — nothing is copied. See the next section for what that rule
  leaves out.
- **`git:`** — a git repo (local path or remote URL). `#<ref>` pins a branch, tag, or commit SHA —
  the standard URI fragment, so a URL's own `user@host` userinfo needs no special-casing; without
  it, the default branch is followed.

Unknown schemes, empty URIs, and empty paths/refs are rejected with an error naming the offending
URI.

## Two ways a folder source comes up empty

Both are the reading rather than a bug, and `FolderSpecSourceTest` pins each direction
(`FolderSpecSourceTest.java:107`, `:90`; the rule itself is `FolderSpecSource.java:22`'s javadoc and
the one-level scan at `:57-59`):

- **A folder pointed at directly yields nothing.** Being a library is the root's only role, so the
  root's own `manifest.yml` is never consulted — only its children are listed. A source addressed
  *at* a pack, rather than at the folder containing it, contributes nothing and the pack is not even
  named; the run built on the empty source is what refuses. The habit to keep: a source is a folder
  **of** the packs you mean to run.
- **Nested packs are passed by silently.** Nothing warns about what a one-level scan skips, so a pack
  that exists and validates is simply absent from a run that could have used it. The repository's own
  corpus exercises the limit: its examples are authored both ways — some directly in `agent-specs/`,
  some one level inside a folder of definitions — so a source pointed at that directory finds the
  flat packs and walks past the nested ones without a word.

## Resolve

```java
SpecSource source = SpecSource.parse("git:https://example.com/org/specs.git#v1.2");
ResolvedSpecSource resolved = source.resolve();
resolved.packs();    // List<ResolvedSpec(root, name, contentHash, validationOk)>
resolved.warnings(); // non-fatal findings (invalid packs, empty source)
```

`packs()` holds only packs that pass `AgentSpecValidator` structure validation (from
`spec-format`); candidates that fail are excluded and named in `warnings`. A source with no valid
packs resolves to an **empty** pack set plus a warning, not an error. Materialization failures
(missing folder, unreachable remote, unknown ref, non-git directory) throw
`SpecSourceException` naming the source and the underlying failure.

## Git materialization + cache

`GitSpecSource` materializes the repository in a local cache — one directory per source, keyed by
the SHA-256 of the full source URI, under `~/.embabel-smith/spec-sources/` (constructor-overridable):

```
<cacheRoot>/<sha-256 of the URI>/.git + worktree at the checked-out ref
```

First resolution clones; re-resolution fetches and re-checks-out the pinned ref (branch pins follow
the remote tip; tag and SHA pins are immutable). A missing or corrupt cache directory (no `.git`)
is replaced by a fresh clone. All git runs non-interactively against the system `git` CLI
(`GIT_TERMINAL_PROMPT=0`). The source is read-only here — publishing into a git source is the
builder's separate write path ([[embabel-smith-builder]]).

## Content hash

Each resolved pack carries a **SHA-256 content hash** computed over its format-owned files —
`manifest.yml`, `goal.yml`, `a2ui.yml`, `references.yml`, `tool-groups.yml`, `mcp.json`, and the YAML
under `steps/` and `types/` (`PackContentHasher.java:43-44`). Files are fed in sorted
relative-path order, so the hash is
order-independent, stable for identical content, and changes when any format-owned file changes.
Non-format files (READMEs, scratch, `types/.gitkeep`) do not affect it. This is the quantity POC 18's
drift detection consumes ([[spec-lifecycle]]).

`references.yml` is in that list because the parsed model does not hold it (`PackContentHasher.java:43-44`):
the other root files — manifest, goal, and the optional `a2ui.yml` — are read by `spec-format` into
the model, but the reference definitions are not — the runtime reads them at run time and they never
reach an `AgentSpec`. So **this hash is the only drift detector that can see an edit confined to
that file**. The same holds for `tool-groups.yml` and `mcp.json` ([[agent-spec-format]]): the runtime
reads them straight off disk and the parsed model never carries them, so an edit confined to either
is visible to the hash alone. The builder's semantic
`SpecContentHash` walks model fields and cannot see what the model never holds; it does carry a
`|refs:` clause per declaring step (`SpecContentHash.java:45-48`, written only when a step declares
something, so a step with nothing to declare keeps the bytes its sidecar already records), which
catches a changed *declaration* but not a retargeted path or a narrowed file list behind it.

## Tests

`mvn -pl modules/spec/spec-sources test` — fully offline: the URI parser (well-formed URIs,
default ref, fragment ref with userinfo, malformed scheme, empty fields), the folder source (one-level discovery,
a pack pointed at directly not discovered, nested packs passed by, invalid-pack exclusion with a
warning, empty-folder warning, missing-root error), the git source (clone on first use, fetch on
re-resolution, branch/tag/SHA pinning, default-branch
following, unknown-ref / unreachable / non-git errors, corrupt-cache recovery), and content hashing
(stable, sensitive to edits, blind to non-format files).
