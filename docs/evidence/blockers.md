# Blockers

Things that are actually blocking, re-verified against this tree on 2026-12-09 and swept against the
module reorganization on 2026-12-24.
Each names the check that shows it, so a reader can re-run it instead of trusting this page. History and
reasoning live in [`backlog.md`](backlog.md) and in memory, not here.

## 1. The published site lags this branch until it lands on `main`

Blocks the publish half of `builder-executes-its-own-packs` 5.3 and `poc27-improves-builder-agentspecs`
9.3. What stands between the site and this branch is a merge, not a setting: `HEAD` here is not an
ancestor of `origin/main` (re-checked 2026-12-09), so nothing this branch changes is published, and a
push to `main` deploys it on its own. The deploy path itself works — the Pages pipeline's runs are green
— and the environment-approval rule once blamed for a failed deploy was in fact the Pages `source.branch`
still naming a deleted branch, corrected on 2026-11-26; that failure mode is gone, and nothing needs a
human but the merge. The site is built from `docs/` alone by `docs/site/build-site.mjs` (ruling
2026-12-24: the wiki section is retired, `.wiki/` stays as ingestion context only).

Check: `gh run list --workflow wiki-pages.yml -L 3` for the green run and its trigger,
`curl -s https://iromu.github.io/embabel-smith/guides/quickstart-studio.html | grep -c 'Build your first agent'`
for what the site serves now, and `git merge-base --is-ancestor HEAD origin/main`, which fails while this
branch is unpublished.

## 2. A2A protocol 1.0 waits on an upstream release

The reused library speaks 0.3: the served card reports `protocolVersion: 0.3.0`, dispatch keys off the
0.3 method names, and discovery is at `/a2a/.well-known/agent.json`, not the current specification's
`/.well-known/agent-card.json` — a 1.0 client will not find this endpoint. Reaching 1.0 means
`io.github.a2asdk` 1.0.0 leaving Alpha, or hand-writing the binding, which the reuse ruling already
rejected. Not work this repo can do.

Check: `grep -rl '<artifactId>embabel-agent-starter-a2a</artifactId>' modules/*/*/pom.xml` returns
`modules/runtime/runtime-a2a/pom.xml` and `modules/runtime/runtime-a2ui/pom.xml` — `runtime-a2a` hosts
the surface, and `runtime-a2ui` has declared the starter too since the 2026-12-20 transport ruling;
`grep -n 'protocol 1.0 is a non-goal' docs/architecture/runtime.md` finds the non-goal stated
against the discovery-path deviation, where the deleted starter's table now lives.

## 3. `/scale` is a decision, not a task

`ScalePane.vue` still renders `PocOnlyPane.vue`. What POC 12 and POC 23 present there is a measurement,
not a capability a user invokes, so wiring the pane means inventing a feature to hang under the name —
which is the failure mode the backlog entry warns against. It stays a stub until someone says what the
pane should do.

Check: `grep -rln PocOnlyPane modules/studio/frontend/src` prints `panes/ScalePane.vue` only.

## 4. Whether the product should ever print a third-party install hint

`SkillspectorSecurityScanner` tells users to `uv tool install` from an NVIDIA release URL; the other
binary-backed scanners carry their own (`gitleaks`, Bandit, Semgrep). On the default path none of those
strings is reachable — the builder requests the binary-free checks only — and `--full-inspection` is the
single route that can surface one. The four tools are already sanctioned as-is, so what is left is a
supply-chain judgement about the *hint text*, which belongs to the human.

Check: `grep -n 'BINARY_FREE_CHECKS = '
modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/skill/SkillInspector.java` and the
`fullInspection` parameter on `SkillInspector.inspect`.
