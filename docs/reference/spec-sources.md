# Spec sources

A **spec source** is where agent specs are read from and written to. Reads live in
`modules/spec/spec-sources` (package `org.iromu.embabel.smith.specsource`); writes live in the builder's `publish/`
package. What a source resolves is an agent spec — format in [`spec-format.md`](spec-format.md); consumers in
[`runtime.md`](../architecture/runtime.md) and [`builder.md`](../architecture/builder.md).

## URI grammar

| Scheme | Meaning |
| --- | --- |
| `file:<path>` (`folder:` accepted as an alias) | a directory whose immediate subdirectories are candidate specs |
| `git:<path-or-url>[#ref]` | a git repository, optionally pinned to a branch, tag or commit — the ref rides in the standard URI fragment |

- An unknown scheme is rejected by `SpecSource.parse` with an `IllegalArgumentException` naming the offending
  URI; it does not list the accepted schemes.
- `SpecSourceException` is reserved for materialisation failures — unreachable remote, unknown ref, missing
  folder.
- The publish path is the one place that names the accepted schemes (`publish/PublishTarget.parse`).

## Discovery

A folder source scans immediate subdirectories and treats a directory as a spec when it has a `manifest.yml`
*and* it validates. Discovery reuses `spec-format`'s validator rather than re-implementing a check, so the two
cannot disagree.

- Deeper nesting is a future concern, not a v1 feature.
- An invalid candidate is a warning and a skip; an empty source is a warning, not an error.
- A published destination holds one directory per spec name, never one per version: versions live in the store
  (§Publishing), never as `spec/v2/` nesting inside a source.

## Git resolution

The implementation shells out to the system `git` CLI rather than using JGit — the CLI brings SSH support,
credential helpers and partial clones for free, where JGit would add a heavyweight dependency with its own
credential configuration.

- Every invocation is **non-interactive** (`-c core.askpass=false`, `GIT_TERMINAL_PROMPT=0`), so a clone cannot
  hang waiting for a password prompt.
- The read path clones with `clone -- <url>` and discovers the default branch afterwards via `symbolic-ref`; an
  explicit `-b` appears only on the publishing path.
- The cache lives at `~/.embabel-smith/spec-sources/<uri-hash>` — one subdirectory per source, keyed by a SHA-256 of the
  URI, so two repositories cannot collide. Re-resolving is `fetch` + `checkout`; a cache directory with no
  `.git` is treated as corrupt and replaced by a fresh clone.
- **A pinned commit SHA is immutable; a pinned branch or tag is not.** Each resolve runs `fetch --all --prune`,
  checks the ref out, and — where `refs/remotes/origin/<ref>` exists — resets hard onto it, so a branch pin
  follows that branch's tip exactly like an unpinned source follows the default branch. Pin a SHA when
  reproducibility is required.
- Local paths are cloned from disk, so the whole path is testable offline; the test suite uses
  `git init --bare` repositories rather than any network remote.

## Read-only, by design

The source layer **reads**. Publishing is a separate write path (`publish/` in the builder), which avoids cache
and write races when the studio runs both sides of the loop in one process.

## Content hashes

`AgentSpecContentHasher` computes a SHA-256 over the spec's format-owned files in sorted order, so the hash is
independent of directory listing order and changes only when content changes. The same value is exposed on
`ResolvedSpec`. The files it counts are `manifest.yml`, `goal.yml`, `a2ui.yml`, `tool-groups.yml`,
`mcp.json` and the YAML under `steps/` and `types/`.

Reference declarations travel in the step files themselves, so an edit confined to one — a retargeted path,
a flipped switch — moves the hash the way an edit to the step does. A spec's `tool-groups.yml` and `mcp.json`
are the other story: the runtime reads them straight off disk and the parsed model never carries them, so
this file-level hash is the only drift detector that sees an edit confined to them.

**This is not the hash the lifecycle's drift detection consumes.** Drift is assessed against the builder's
`SpecContentHash`, a semantic hash over the parsed model (goal, steps, types). The two quantities differ by
construction and never match each other; `SourceService` records that using `AgentSpecContentHasher` on the sidecar
would produce permanent false drift.

## Publishing

Publishing writes a spec into a source. One path serves all three publishable units — an agent spec, a skill
folder, a multi-agent specification — because the publisher was generalized to *"a named directory of files"* rather than
staying spec-specific; hence the collision gate and the no-push rule are stated once, for every target. Only
`agent-spec` and `skill` are selectable with `--target`; the process is generated alongside every agent-spec
build, not chosen.

| Behaviour | Rule | Why |
| --- | --- | --- |
| Target grammar | the same grammar as reads — `file:` (with `folder:` as an alias) and `git:` | one grammar for the whole system |
| Name collision | a CLI publish is refused unless `--overwrite` is passed; the improvement loop passes it, so its destination directory is replaced | a silent overwrite of someone else's spec is the worst default, and the flag is a human being asked to confirm a replacement — an ask the loop cannot answer for |
| Git publish | **`--push` is required** — a git target without it is refused | a no-push commit lives only in the publisher's temporary clone, which `close()` deletes; reporting success would claim a publish the remote never saw |
| Commit message | `embabel-smith: publish <unit> (baseline <score>)` | the baseline the improvement loop later compares against is in history |
| Reported location | `folder:` → the directory it wrote; `git:` → `git:<repo>[#ref]`, keeping the target's ref | a location must still be true when read. `SpecSource.parse` reserves the URI fragment for refs — a spec name there reads as a ref that does not exist; the repository and its ref resolve to the published spec as a validated member of the library the resolver scans |

Implementation: `publish/FolderPublisher`, `publish/GitPublisher`, `publish/PublishTarget`, with
`publish/CollisionException` for the gate.

### Loop publishing and versions

A loop publish has a second destination, and that is where its history lives.

- `FolderPublisher` names the directory it writes from `Publishable.name()`, so the artifact's version is
  nowhere in the path and a republish replaces the directory.
- `LoopPublishPolicy.publish` then records the spec it just published through
  `ProcessStore.saveAgentSpecWhenConfigured`. The studio's `specs` table is keyed by `(name, version)` — the version
  the artifact declares, or `1.0.0` for one that declares none.
- **A bare spec name means that spec's highest version**, compared segment by segment and numerically where a
  segment is a number, in `store/ProcessStore` rather than in a query; the listing resolves through the same rule
  so it cannot disagree with a load.
- A studio with no database bound records nothing and still publishes.
- The default version has exactly one definition, `AgentSpecEntity.DEFAULT_VERSION`, read by `store/ProcessStore` and
  the specs-key migration; nothing derives it from a persisted row — a second definition is how a republish starts
  landing in a version nobody loads.
- The fallback is reachable: `AgentSpecManifest` documents a version as required, but the group-1 validator has no
  version check, so a manifest that omits one arrives at publish as `null`. A skill folder's `metadata.version` is
  not read at all — out of scope by decision.
- Two alternatives were tried and rejected, and both constrain the next change here: resolving a bare name to the
  highest *non-retired* version, which would couple storage to the runtime's lifecycle gate — the store would have
  to know a state it does not own — and an explicit `current` pointer, which is promote/rollback flexibility nobody
  has asked for.

### Reported location

The location is one value, stated in the source's own terms, and every surface that reports it prints it
unchanged: `BuildResult.report()` and `skill/SkillBuildResult.report()`, the studio's `PublishInfo`, and the
loop's approve response. To read the files of a git-published artifact, read them from the source — that is what
a git source is.

## Failure behaviour

Failures are explicit and actionable, never a stack trace from the transport layer: unreachable remote, unknown
ref and missing folder each get their own `SpecSourceException` naming what was attempted and what would fix it.
An unknown scheme is the exception to that pattern — an `IllegalArgumentException` from parsing that names the URI
but not the accepted schemes.

## Evidence

- URI grammar and rejections — `SpecSourceParseTest` (`unknownSchemeIsRejected`, `gitUriWithUserinfoAndFragmentParses`,
  `gitUriWithEmptyRefIsRejected`).
- Discovery, skip-on-invalid, git resolution, cache, pinning — `FolderSpecSourceTest`, `GitSpecSourceTest`
  (`pinnedShaIsImmutableWhenTheRepoGainsCommits`, `unpinnedSourceFollowsTheDefaultBranchTip`,
  `corruptCacheIsReplacedByAFreshClone`, `unknownRefFailsNamingTheMissingRef`).
- Content hashes — `AgentSpecContentHasherTest`; the semantic hash it must not be confused with —
  `SpecContentHashTest`.
- Publish grammar, collision gate, commit-not-push, location reporting — `PublishTargetTest`, `PublisherTest`
  (`aFolderCollisionBlocksUnlessOverwrite`, `aSkillCollidesInAGitSourceAndOverwriteReplacesTheDirectory`,
  `aGitSourceKeepsEveryPublishOfOneNameAsACommit`).
- Bare-name highest-version resolution and the default version — `ProcessStoreTest`.
- Checked-in specs validate through the source path — `CheckedInAgentSpecsValidateTest`.
