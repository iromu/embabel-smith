# Blockers

Things that are actually blocking, re-verified against this tree on 2026-11-22 (§1 again on 2026-12-03).
Each names the check that shows it, so a reader can re-run it instead of trusting this page. History and
reasoning live in [`docs/evidence/backlog.md`](docs/evidence/backlog.md) and in memory, not here.

## 1. The published site lags this branch until the wiki lands on `main`

Blocks the publish half of `builder-executes-its-own-packs` 5.3 and `poc27-improves-builder-agentspecs`
9.3. The deploy path itself works: the Pages pipeline's last run (`45845406928`, 2026-11-26,
`workflow_dispatch`) is green, and the served `smith-builder` page already says the improvement engine
lives in `builder/improve`. So the site no longer contradicts the repo about that.

What stands between the site and this branch is a merge, not a setting. The 2026-11-22 note on this page
blamed an environment-approval rule that refused `main` deploys; that was the Pages `source.branch` still
naming a deleted branch, corrected on 2026-11-26, and the failure mode it described is gone. Nothing else
needs a human: `HEAD` here is not an ancestor of `origin/main`, so nothing this branch changes is
published, and a push to `main` deploys it on its own.

Check: `gh run list --workflow wiki-pages.yml -L 3` for the green run and its trigger,
`curl -s https://iromu.github.io/embabel-smith/features/smith-builder.html | grep -c 'builder/improve'`
for what the site serves now, and `git merge-base --is-ancestor HEAD origin/main`, which fails while this
branch is unpublished.

## 2. A2A protocol 1.0 waits on an upstream release

The reused library speaks 0.3: the served card reports `protocolVersion: 0.3.0`, dispatch keys off the
0.3 method names, and discovery is at `/a2a/.well-known/agent.json`, not the current specification's
`/.well-known/agent-card.json` — a 1.0 client will not find this endpoint. Reaching 1.0 means
`io.github.a2asdk` 1.0.0 leaving Alpha, or hand-writing the binding, which the reuse ruling already
rejected. Not work this repo can do.

Check: `grep -rl '<artifactId>embabel-agent-starter-a2a</artifactId>' prod/*/pom.xml` returns
`prod/embabel-smith-runtime/pom.xml`, which hosts the surface, and
`prod/embabel-smith-studio/pom.xml`, which serves it only under `smith.a2a.enabled`;
`grep -n 'protocol 1.0 is a non-goal' docs/architecture/runtime.md` finds the non-goal stated
against the discovery-path deviation, where the deleted starter's table now lives.

## 3. `/scale` is a decision, not a task

`ScalePane.vue` still renders `PocOnlyPane.vue`. What POC 12 and POC 23 present there is a measurement,
not a capability a user invokes, so wiring the pane means inventing a feature to hang under the name —
which is the failure mode the backlog entry warns against. It stays a stub until someone says what the
pane should do.

Check: `grep -rln PocOnlyPane prod/embabel-smith-studio/frontend/src` prints `panes/ScalePane.vue` only.

## 4. Whether the product should ever print a third-party install hint

`SkillspectorSecurityScanner` tells users to `uv tool install` from an NVIDIA release URL; the other
binary-backed scanners carry their own (`gitleaks`, Bandit, Semgrep). On the default path none of those
strings is reachable — the builder requests the binary-free checks only — and `--full-inspection` is the
single route that can surface one. The four tools are already sanctioned as-is, so what is left is a
supply-chain judgement about the *hint text*, which belongs to the human.

Check: `grep -n 'BINARY_FREE_CHECKS = '
prod/embabel-smith-builder/src/main/java/com/embabel/smith/builder/skill/SkillInspector.java` and the
`fullInspection` parameter on `SkillInspector.inspect`.

---

## Decided, so nobody reopens them

- **Sidecars are never spawned from the browser.** Reported, never started: a browser-reachable tool
  that launches host processes is a remote-code-execution surface.
- **POC 27 ships its `not proven` verdict as its result.** Its task 10.2 was never an endpoint blocker —
  the candidate prompt never contained the eval input, so six "different" tasks sent six identical
  requests.
- **`publish-keeps-versions` 3.2 is withdrawn** by its own design decision 7 (keep the `--overwrite`
  flag), and `builder-live-example-tests` 3.1 is superseded by its proposal's Direction change. Neither
  was ever pending work; both are now ticked as closed-by-ruling, with the code re-checked against each
  ruling rather than the paragraph taken on trust, so the tree's open-box count says what it means.

## Cleared while this page was being written (2026-11-22)

- **`docs/architecture/builder.md` is no longer held.** It carried 19 uncommitted lines — the `### As a native
  binary` section — from the session doing the native-image work, which is what kept
  `builder-executes-its-own-packs` 5.2 and `poc27-improves-builder-agentspecs` 9.2's third clause open.
  That work landed as `a4200e2` and reached this branch through the merge of `origin/poc/iteration-2`, so
  `grep -c 'As a native binary' docs/architecture/builder.md` prints 1. The two tasks are ordinary work now, not
  blocked: 9.2's third clause (add the builder packs to that page) is open to whoever takes it, and 5.2's
  own note already says there is no new default to write.
- **The native reflection entry for `ToolGroupMetadata$Companion` exists** — `builder-native-hints`
  registers it with `allDeclaredMethods`, and its comment names the exact startup failure the note
  predicted: the factory's JVM name contains a hyphen, so no source line names it and a tracing run
  alone would come back empty.
- **The studio frontend typechecks.** `npx vue-tsc --noEmit` exits 0 with no output at this HEAD, so the
  two `compose.model.test.ts` errors that gated POC 27's task 10.1 are gone, and the frontend half of
  `builder-owns-improvement-loop` 6.2 describes shipped code.
- **`builder-owns-improvement-loop` has no unchecked task left**, including 6.1 and 6.2, both settled by
  command rather than claim.
