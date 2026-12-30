---
title: "Wiki ingest log"
type: "note"
status: "active"
language: "default"
updated_at: "2026-12-30"
---

# Wiki ingest log

The per-pass notes that used to sit in `index.md` as a comment block, in append order and with their
prose untouched. Paths and section names inside them were repointed to the current tree, so a pointer
still lands somewhere; shorthand mentions the sweep could not match (`docs/05`, `docs/12`) keep the
numbering of the day they were written. They record what each ingest pass covered, what it refused to
believe, and why it did or did not move `last_commit`. They are not current state — for that read
[[what-is-embabel-smith]] and the pages it links.

<!-- Full ingest 2026-12-30 (fc620eff → 0150bde1, 2 commits / 66 files). The iteration-13 wave's
landing tail — the remainder of the checkpoint's held full ingest. The agents.yml wire and its
AgentSpecEntry provenance form had already been described by the scoped pass above; this pass
verified those five pages current against HEAD: two-candidate-build and embabel-smith-builder cite
agents.yml in their publishable layouts, product-phase's November paragraph carries the move, and
the studio's backend strings (StoreController, AgentSpecUploadController) and compose/model.ts's
ComposeAgentSpecEntry agree with the wire. The spec-diagram skill got its dedicated prose:
[[spec-diagram-skill]] added — the multi-agent merge (renderMultiAgent mirroring the studio's
multiAgentSpecToGraph), SpecDiagramRefresh writing each agent directory's own README, the CLI's
diagram dispatch on manifest.yml / agents.yml, the README markers, and the skill card beside it;
every flat specification's README in agent-specs/ carries its graph section (the corpus's ten new
per-agent READMEs and five skill cards are content instances, noted not given prose — the card
shape is skill-card-generator's, already covered). [[build-tooling]]'s workflow coverage was
rewritten: the wiki-pages paragraph had been describing the retired .wiki deploy — the workflow now
deploys the docs site (docs/ via docs/site/build-site.mjs, the guide promoted to the landing page,
dependencies installed with npm ci from docs/site/), and the release wave's three workflows are
covered (main.yml's coverage build + SNAPSHOT publish on main with its [skip-ci] hatch, tags.yml's
Central deploy on v* tags, manual release.yml's auto-increment) over the pom's publish profile
(pom.xml:144, GPG signing + Sonatype central-publishing); "three workflows to four" became seven.
One studio citation re-anchored: embabel-smith-studio-storage's AgentSpecUploadController capture
call moved a line (:255 → :256); StoreController's :97 and :205 verified unchanged. The owed list
closed: the CI coverage landed here, and the Pages re-publish cleared itself — the wave's merge to
main pushed docs/** and wiki-pages.yml ran green on it (2026-12-30, run 52807741271). Lint clean
over the touched pages; all source_paths resolve at HEAD. `last_commit` advanced to 0150bde1. -->

<!-- Agents.yml ingest 2026-12-30 (34aa62cf). The multi-agent specification's manifest moved from
process.yml to agents.yml, and its agents list gained a second form: an entry is the member's bare
specification name, or an object carrying its computedHash, version, createdAt and updatedAt beside
the name (AgentSpecEntry — it reads either form and writes back the form it was read as, so a
name-only manifest writes the bare names it always did and the store's stored JSON keeps parsing).
The manifest's process / version keys were untouched — only the file moved. The five pages describing
the wire were corrected: [[agent-spec-model]] (the writer and reader filenames, the manifest's entry
form, the AgentSpecEntry round-trip clause), [[studio-workspace-shell]] (the import preview's
routing filename), [[two-candidate-build]] and [[embabel-smith-builder]] (the MultiAgentSpecPublishable
layouts), [[product-phase]] (the November paragraph's "the file is still process.yml" claim rewritten —
the file moved on 2026-12-30, and a specification published before the rename needs its manifest
renamed to read). The frozen poc/ tree keeps its own process.yml reader/writer pair behind the poc
profile, as the freeze ruling holds; the historical entry below naming process.yml "not moved" stays
untouched — it records that pass, not current state. last_commit held — this pass is scoped to the
wire's description; a07ab093's flat-spec graph sections since the checkpoint are not covered, and a
full ingest is still owed. -->

<!-- Nomenclature ingest 2026-12-30 (400fb2fa → fc620eff). The pack-retirement wave — ruled 2026-12-30
in ea37f2da, landed as c9a07e52, followed by 00071ffd's test-constant renames and 95897fef's audit
corrections — propagated across the wiki. Every pack / packs / agents-pack token in page prose,
camelCase identifiers and hyphenated compounds was renamed to the specification vocabulary (agent
specification, multi-agent specification, spec): the builder's generator, validator, recommender and
test names (writeMultiAgentSpec, validateSpec, checkAgentSpecReferences, builderSpec,
SkillBuilderServiceFromMultiAgentSpecTest, …), the studio's frontend loaders and graph helpers
(openStoredAgentSpec, syncGraphToSpec, specToGraph, …), the store wire kinds and endpoint prose, and
the hyphenated compounds (per-spec, multi-agent, graph-to-spec). Preserved verbatim: the frozen
poc-27 on-disk names (BuilderPacks, packsRoot, withStepPrompt, BuilderPackCandidateTest), the frozen
POC runner parameters (CompositionRunner's packDirs, AdapterRunner's packDir), the BUILDER_PACK_DIR
environment variable, the historical references (the 'skill-pack' rename, the 'N-pack process' jargon,
the retired run-a-pack.md guide, the builder-executes-its-own-packs change name) and every package-sense
token (package, repackaged, prepare-package, unpack). [[spec-references]] was renamed from
pack-references — title, H1 and every inbound link — and the stale adversarial-bug-hunt-2026-12 page
had its two source reports' move to the gitignored .qwen/handoff/ agent state recorded, its
source_paths re-pointed to docs/evidence/backlog.md and its four current-behaviour pack phrases
cleaned. [[architecture]]'s module-map reference moved off the retired graphviz SVG onto the mermaid
block in docs/architecture/modules.md. The spec-diagram skill (18ade3b2) landed after the checkpoint
and is noted, not given dedicated prose. Historical ingest-log links were repointed to the current
tree per this log's standing rule — this rename's [[spec-references]], plus the pre-existing
smith-builder / smith-runtime / smith-studio* references the iteration-6 rename (9bf3981f) had left
dangling. Lint ran clean over all pages: 0 broken links, 0 orphans, 0 unresolved source_paths.
`last_commit` advanced to fc620eff. -->

<!-- Full ingest 2026-12-30 (2f5b13f9 → 400fb2fa, 122 commits / 345 files). The iteration-13 wave.
New pages: [[output-guardrails]] (POC 32 — three targets × two mechanisms × six concerns, agent- and
step-level scopes composing as a union, three run-level seams, `secrets` the only concern with
built-in detection today, model-based rails logged not enforced, resumed runs fail closed),
[[skill-knowledge-alignment]] (POC 33 — seven detectors, four CRITICAL fail-before-delivery, three
WARNING log-only, prescriptions snapshotted at ingest because `skills/` is outside the pack content
hash), [[llm-role-ontology]] (eight chat roles plus the decision/classification/embedding families,
scaffolded into every module's `application.yml`, resolution order modelSelectionCriteria > model >
role), [[adversarial-bug-hunt-2026-12]] (21 findings fixed 2026-12-29, each pinned by a regression
test — path containment via `SpecPaths`/`UNSAFE_NAME`, write refusals, publisher git-push
requirement, process-tree cancellation, script-engine budgets, strict trust-tier parsing, SSE
timeouts, staged-directory cleanup; ten investigate-only leads stay open). Updated:
[[agent-spec-format]] and [[agent-spec-model]] (`GuardrailSpec`, the `SpecPaths` containment rule,
the manifest `guardrails` key, jar-extraction containment, writer stale-dir cleanup and write
refusals), [[validation-codes]] (~40 line citations re-anchored by grep-mapping every code string
against HEAD, six new codes, groups 12 and 13 added, and the `GUARDRAIL_UNKNOWN_KEY` documentation
gap in `docs/reference/spec-format.md` flagged as a repo gap, not invented),
[[embabel-smith-runtime]] (the guardrail seams and dispatch, the alignment checker, the resume
lifecycle gate, `StagedDirs` cleanup), [[spec-lifecycle]] (resume re-reads the lifecycle gate, so
retiring a pack revokes its parked runs), [[a2a-endpoint]] (`message/stream` dispatches on a
virtual-thread executor so the emitter timeout can fire; the per-pack card vs source-wide gate tier
divergence), [[spec-sources]] (git runners ride temp files, not pipes, so the bounded waits are
live; `skills/` outside the hash allowlist), [[trust-tiers]] (source-wide `checkTier`,
`parseStrict` on both request surfaces), [[model-endpoint]] (the eight-role work-kind vocabulary),
[[build-tooling]] (offline verification reshaped push-only with a `~/.m2` cache), and
[[what-the-pocs-prove]] (POC 32 and 33 rows; the wave extended to 24–33). The model-name catalog
rename (`instruct`/`thinking`) needed no sweep — the wiki never carried the old names except as the
rename note on [[llm-role-ontology]]. Source paths verified at HEAD (1050 across the corpus); link
lint clean apart from the dated entries below's pre-rename names, left as history. -->

<!-- Full ingest 2026-12-26 (ae470157 → 2f5b13f9, 21 commits / 487 files). The owed full ingest after
six named teammates produced zero work over ~21h; user ruled "Do it all myself now". Executed solo
across six waves. New pages: [[msteams-surface]] (Adaptive Cards, widget-bridge gap, AI-disclosure
greeting, Playground loop), [[scada-control-room]] (POC 30, verdict proven), [[hitl-form-step]] (POC 31,
verdict binds). Runtime page rewritten: form steps (`SmithFormStepSpec`, `FormAwaitable`,
`FormParkAction`, `FormAwaitableSerializer`, `FormStepAutoConfiguration`), goal staging
(`SmithGoalSpec`), subagent composition (`Subagent.byName` vs smith-built delegating tool),
thread-scope streaming (`ScopePropagatingAsyncer`, `TokenDeltaRegistry.openThreadScope`), model-pinning
report (`modelNotes()`), references refactored from `references.yml` to inline `ReferenceSpec`
declarations, Jackson 3 migration across runtime-common. Module count corrected to twenty-one leaf
modules (seven families + three standalones) after `runtime-msteams` landed. All Embabel 1.5.5
references swept to 1.5.6 (platform pin bump at `2f5b13f9`). Deleted guides (`run-a-pack.md`,
`build-and-run-containers.md`) re-pointed in getting-started and build-tooling. CopilotKit quickstart
gained auto-ontology widgets capture + timeout notes. Skill build answers with the pack it built
(SKILL.md + scripts); promised-but-missing scripts become blocking redraft findings. Studio Author pane
build fix (q-select emit-value). Babel-tower art iterations noted but not covered (root PNGs/HTML, no
product surface). Source paths verified at HEAD; link lint clean. -->

<!-- Scoped ingest 2026-12-23 (the `references.yml` retirement; `da69addd` with the docs wave
`3010f8e9`/`84cab4f5`/`0d1dd3cc`, checkpoint held). The pack's reference declarations moved off the
sidecar `references.yml` into the step files' own `references:` key: `ReferenceSpec` (name, kind,
path, scripts, unfolding) is a component of `ActionStepSpec`, the writer emits it, a name-only entry
round-trips byte-identically, and `REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` is retired with the
file. Six pages corrected: [[spec-references]] (the declarations-in-the-model shape,
`REFERENCE_CONFLICT`, current validator and `PackReferences` anchors), [[agent-spec-format]] (layout
tree without the sidecar, the references section rewritten, validation group reworded),
[[validation-codes]] (groups 6 and 8, the code table re-anchored to HEAD, the retired advisory row
removed, `REFERENCE_CONFLICT` added), [[spec-sources]] (the hash allowlist lost the sidecar; the
`|refs:` clause now carries the whole declaration, so a retargeted path is visible),
[[progressive-disclosure]] (the dead `references.yml` source path replaced, the declaration
citation re-pointed), [[agent-spec-model]] (the check-family paragraph re-anchored). Two debts the
full ingest owes: the subagent and form-step codes (`SUBAGENT_UNNAMED`, `DANGLING_SUBAGENT`,
`DANGLING_TOOL`) and the test classes `AgentSpecSubagentTest`, `AgentSpecFormStepTest` and
`AgentSpecTypeDuplicationTest` are not yet on [[validation-codes]]; and the wave-1 `llm`/`tools`
writer closure left the `KEY_NOT_PRESERVED_ON_REWRITE` row of [[validation-codes]] and the "three
keys between implemented and refused" paragraph of [[agent-spec-format]] describing the
pre-`700cc855` shape — both pages agree on the stale claim, so the correction is one pass over the
pair. `last_commit` held: full ingest still owed. -->

<!-- Scoped ingest 2026-12-23 (the demo flag wave; `88253b84`, checkpoint held). The admin
server's demo mode left the `demo` profile for a feature flag: the three `@Profile("demo")`
components (`DemoRunScript`, `DemoRegistration`, `DemoRuntimeController`) gate on
`embabel-smith.admin.demo.enabled` via `@ConditionalOnProperty` — off by default, the admin-client
idiom in the same namespace as the probe cadence — and `DemoProfileIT` became `DemoFeatureFlagIT`,
enabling the flag by property under no active profile. [[admin-surface]]'s demo bullet restated
around the flag and its source list re-pointed to the renamed IT. `last_commit` held: full ingest
still owed. -->

<!-- Scoped ingest 2026-12-23 (the admin server's disk-persistence removal; `865e4916`, checkpoint
held). The operator ruled that admin writes no file state: `RegistryStore` (the `registry.json`
writer at mode 0600 under `~/.embabel-smith/admin`) and `MetricsHistoryStore` (the
`metrics-history.ndjson` writer) came out with `AdminServerProperties` and the directory property,
the registry and the metrics ring live in memory only, and a restart starts empty with the runtimes
re-registering by push or by hand. [[admin-surface]]'s registry and metrics claims corrected to the
in-memory shape and its source list pruned of `MetricsHistoryStore.java`; the front door's admin
paragraph gave up "a metrics ring that survives restarts". The 2026-12-21 entry's "persisted
hour-long metrics ring" is history — the ring no longer persists. `last_commit` held: the
checkpoint predates the whole iteration-11 admin wave's landing, full ingest still owed. -->

<!-- Scoped ingest 2026-12-23 (the a2ui-render extraction; `5522b987`, checkpoint held). The A2UI
rendering machinery left `runtime-common` for a new `a2ui` family — `modules/a2ui/a2ui-render`
(package `org.iromu.embabel.smith.a2uirender`): `A2uiEmitter`, `LayoutDocuments`, the five Jinja
flow templates, the built-in `chat` layout and the twelve golden fixtures moved by `git mv`, and
`runtime-common`'s pom dropped jinjava and gained an enforcer rule banning
`org.iromu.embabel.smith.a2ui:*`, so no engine consumer carries presentation code;
runtime-a2ui and runtime-copilotkit depend on the render contract directly. [[a2ui-surface]]'s
four moved source paths re-pointed (emitter, layout resolver, built-in layout, response golden)
and its machinery claims corrected — the machinery's home, the layout document's path, the
goldens' home — and its source list grew the contract module's pom; [[copilotkit-surface]]'s
directory anchor and two prose claims re-pointed; [[build-tooling]]'s goldens-location sentence
corrected — the renderings' goldens now sit beside the contract in `a2ui-render`, the trace
goldens stay in `runtime-common` under `trace/`; the front door's surfaces paragraph gained the
family. The checkpoint is held: 65 other commits since `ae470157` — the msteams surface, the
admin control room, the spec-format gap-fix waves, the studio build stream — sit outside this
scope, so a full ingest is still owed. -->

<!-- Scoped ingest 2026-12-21 (the iteration-11 admin wave; 7 commits `09fb44df`..`7320a928`,
checkpoint held). The admin surface grew a server-side board cache — every registered runtime's
board refreshed on a five-second schedule and served to the dashboard, metrics, observation and
board reads, with `GET /api/admin/runs` merging the fleet's listing server-side — hash-routed
views with a stale flag and visibility-aware polling, a Signals view over the failure-signal
classifier, per-runtime reachability transition histories, a runtime drill-in under the fleet tab
(`#fleet/<identity>`), a persisted hour-long metrics ring (`metrics-history.ndjson`, seeding the
sampler at boot), and a CSV export of the runs table. [[admin-surface]] was rewritten around them
— six views, the cache, the transitions, both drill-ins, the export — and its `source_paths` grew
the cache, the reachability pair, the signals pair, the history store and `export.ts`; the front
door's admin paragraph took the six views and the wave's nouns. The checkpoint is held: one
non-admin file (`modules/studio/.../store/StoredSpecInfo.java`) changed since `ae470157` and sits
outside this scope, so a full ingest is still owed. -->

<!-- Full ingest 2026-12-21 (the README wave; 26 files since `77818ac8`, 6 commits, checkpoint
advanced to `ae470157`). The wave gave every product family its own README — the five aggregators
(`builder/`, `runtime/`, `skills/`, `spec/`, `tools/`), the admin family's three pages (the
aggregator, the client, the server — each endpoint, route, property default and constant traced to
current code), and `poc/poc-support`'s page (the copies repackaged to the layout the POC sources
import: the product's spec format sits under `smith.specformat`, the copies under `smith.common`);
`modules/README.md` grew the admin-client and admin-server rows and named `admin/` in the aggregator
list; the five architecture docs each gained a graphviz diagram under `docs/assets/diagrams/` (the
module map with both enforced bans, the build pipeline, the improvement loop, the run flow, the
trust/lifecycle gates); and `docs/architecture/admin.md` caught up with the tree — the steps
endpoint, five surfaces carry the client with only the a2a and a2ui launchers setting the flag, the
no-trace-store bullet. Four pages corrected against it: [[architecture]]'s three "verbatim copies"
claims and [[product-phase]]'s spec-format row give way to the repackaged account — individual files
can still be byte-identical (`PromptTemplates` and the seven builder jinja prompts diff clean
against the product copies, verified by diff) but the tree as a whole is repackaged, not verbatim;
[[architecture]]'s engine now rides five served surfaces (copilotkit joined the four);
[[product-phase]]'s admin-client row moved four surfaces → five and gained the steps endpoint;
[[admin-surface]]'s trace bullet took the doc's new framing and the three admin READMEs joined its
`source_paths`. The a2a and a2ui pages were verified current — their admin-client prose already
matched the updated doc. All 954 `source_paths` resolve at HEAD; zero broken links. -->

<!-- Full ingest 2026-12-21 (the iteration-10 wave; ~326 files since `3a2957f1`, 68 commits landing
at `f072769a`, checkpoint advanced to `77818ac8` after two trailing doc/javadoc commits — `4b4b0d8f`
a Javadoc re-wrap, `77818ac8` two doc-claim fixes — were verified against the corpus and found to
invalidate no page). The wave carried the surfaces' replatforms and the runtime's growth: the A2UI
surface rides its own A2A leg (hand-rolled JSON-RPC/SSE client, the official Lit renderer, the AG-UI
endpoint removed, the approved catalog narrowed 28→20) and the CopilotKit surface became a
single-process runtime — both verified current from the 2026-12-20 scoped pass rather than rewritten;
the admin server became a tabbed workspace (topbar fleet reading, five views, the run drill-in with
timeline and canvas sub-tabs, the dashboard/metrics/demo packages, concurrent board pulls, the
local-profile default); the runtime grew `embabel-smith.skills-dir` — five location forms, the
`runtime-skills` container offered to every step of every agent, `RemoteSkills` fetching the git and
lock-file forms — plus the `platform-endpoints` gate and the reply-streaming package (`stream-replies`,
on by default only where a surface listens); every prompt in the repo moved from hardcoded Java into
jinja templates behind `PromptTemplates`, each carrying a changelog header; the studio gained the H2
fallback with on-demand migration, the Improve button over prompts/skills/scripts, the planner choice
with graph-to-pack sync, the one-list store, alphabetical selectors and the empty boot canvas. The
two run guides (`rerun-a-poc`, `run-the-loop`) were retired at `4df37ce9` with dangling references
left standing in `docs/` — every wiki citation re-pointed and the orphaned per-POC commands stated
plainly, never re-homed. Drift swept in four disjoint batches (admin + served surfaces, studio,
builder + prompts, overview + verification): 27 pages owned, 23 updated, 4 verified OK left untouched
([[two-candidate-build]], [[agent-spec-format]], [[a2ui-surface]], [[copilotkit-surface]]); the front
door's guide list, storage fallback, admin-client count (five surfaces carry the client, only the a2a
and a2ui launchers switch it on) and skills key set corrected. Repo-side debt flagged, not fixed:
`docs/` still links the retired guides, the POC module READMEs print `mvn -pl poc/…` without
`-Ppoc` so they fail as printed, `.gitleaks.toml`'s allowlist names a pre-rename builder path, and
the copilotkit pom's admin-client comment promises a launcher flag the launcher does not set. All 949
`source_paths` across 60 pages resolve at HEAD; zero broken links; the theme, streaming-guard,
metrics-ring and jinja-changelog claims were spot-checked against source. -->

<!-- Scoped ingest 2026-12-20 (the generated-interfaces wave's wiki half; two pages, the
checkpoint held at `3a2957f1` with 55 commits since). The wave moved the A2UI rendering machinery
from `runtime-a2ui` into `runtime-common` — `A2uiEmitter`, `LayoutDocuments`, the flow templates,
the built-in `chat` layout and the twelve emitter goldens, under package
`org.iromu.embabel.smith.runtime.a2ui` — and gave `runtime-copilotkit` a second answer: a run whose
pack declares a presentation rides an `ACTIVITY_SNAPSHOT` under the `a2ui-surface` activity type
with the emitter's operations under `a2ui_operations`, drawn by the frontend's
`A2uiSurfaceRenderer` through `@a2ui/web_core`'s v1.0 `MessageProcessor` (the root processor, the
package's built-in A2UI renderer being v0.9) against the basic catalog plus `Code` and `Chart`,
the same 20 approved names; an undeclared pack keeps the text-message triple. [[a2ui-surface]] had
its four moved source paths re-pointed and its body told where the machinery now lives;
[[copilotkit-surface]] gained the gate, the stable renderer registration, `GET /api/layout`, the
draft-token `STATE_SNAPSHOT` (`embabel-smith.stream-replies`) and corrected test counts (22 unit
tests, the three-test `CopilotKitRunIT`). Verified against HEAD before writing: the gate and the
endpoint read in `CopilotKitController`, the renderer and catalog in full, both gate directions in
`CopilotKitRunIT`, the golden fixtures confirmed moved, and the frontend confirmed not to consume
`/api/layout` yet — the page says what the endpoint serves, not that the chat renders it.
`last_commit` held: the pass covered two pages of the tree, so the full ingest is still owed. -->

<!-- Full ingest 2026-12-18 (the iteration-9 wave; ~170 files since `c5b6db80`, 50 commits landing
at `3a2957f1`). The wave carried seven threads: the pack's own runtime wiring (an optional
`tool-groups.yml` and `mcp.json` per pack — twelve new validation codes, both counted by the content
hash, `auto-ontology` carrying both so the pack is fully self-describing), the engine choosing the
goal of a message that names none (Embabel's `Ranker` ranks the deployed goals; a boot without the
bean keeps the refusal; every host passes its ranker through), the admin wiring's completion (all
four runtime surfaces carry `admin-client`, the push carries `selfUrl` and a `name:port` default id,
the server adopts it into URL-less entries and seeds a terminal run's flow from its recorded steps,
and the ITs stay out of the real registry through test shadows — though the beans are
servlet-conditional, so cli and tui never load the client), the TUI's four screens retiring into one
chat view (transcript over a pinned composer, `/` goal autocomplete, `Ctrl+E` collapsible fields, the
four `chat-*` goldens replacing the eight run-screen ones, the run-screen screenshot deleted), the
A2A root rendering the agent card from a Jinjava template behind a default `local` profile, the a2ui
surface shipping the introspection and event reach the admin observer pulls over, and the studio's
splash → welcome boot with the design-language wave and `/author`'s build-without-publish.
`run-loop.sh` and the package-audit page were removed; the `quickstart-studio` guide joined the
guides family; the README's POC count corrected to 29 numbered POCs.

The drift was swept mechanically — every page's `source_paths` intersected with the wave's 169
changed files, leaving 43 candidates — and 37 were split into four disjoint batches corrected in
parallel (spec format + engine, surfaces + admin, studio + builder, overviews + docs): 30 pages
updated, 7 verified OK and left untouched ([[runtime-adapter]], [[embabel-smith-studio]],
[[validate-before-write]], [[two-candidate-build]], [[what-is-embabel-smith]],
[[what-the-pocs-prove]], [[native-binary]]). Two wave commits had already carried their own wiki
half — `288fe7c3` for the agent-card page, `b25d5b02` for the canonical `file:` spelling — and both
halves verified rather than redid. The front door carried its own corrections: the dead `run-loop.sh`
bullet, the splash → welcome boot, `auto-ontology`'s two new declarations, the admin-client wording
(the web-served runtimes install it; the servlet-conditional caveat lives on [[admin-surface]]), the
TUI as a chat, and four new "where do I look first" rows. The six unowned pages whose cited docs the
audit wave touched ([[skill-generation]], [[skill-script-javascript]], [[skill-scripts-graaljs]],
[[skill-scripts-graalpy]], [[upstream-example-corpus]], [[model-endpoint]]) were checked by hand:
five needed nothing; [[model-endpoint]]'s one line anchor moved with the design-language wave and was
re-anchored. The corpus stands at 60 pages and 853 `source_paths`, all resolving at HEAD (the 10
directory anchors included); the broken-link hits are the dated history above and one grep pattern
inside a code span. Out of scope, reported not fixed: the invariant count now reads three different
ways across `README.md` ("ten"), `docs/reference/spec-format.md` ("Eleven") and
`agent-specs/README.md` ("nine"); `docs/index.md` does not list the new quickstart guide;
`docs/architecture/modules.md` still says admin-client is installed by both web-served runtimes and
still says `folder:` where the sources now say `file:`; the backlog's §Pending intro counts four
boxes against a five-row table; and `runtime-a2a/README.md` says 1.5.4 where the root pom pins 1.5.5.
-->

<!-- Full ingest 2026-12-17 (the iteration-8 wave; ~378 files since `a9b74b06`, landed as one
squashed commit `8b6b68d8` merged as `c5b6db80`). The wave carried six threads: the admin family
(`modules/admin/{admin-client,admin-server}` — the read-only fleet window on :18091), GraalPy as
the second in-JVM script engine (POC 29's verdict: build the engine, JVM-only; native binaries
refuse `graalpy`), the pack's declared `a2ui.yml` response rendering as widgets from the terminal
to the playground (the A2UI surface replatformed onto Vite + Vue 3 + CopilotKit, the AG-UI
endpoint added, all five flows carrying emitter templates and goldens), the config-key unification
(`embabel-smith.{source,trust-tier,trace-dir,layout}` replacing the per-surface copies, the tier
defaulting HIGH everywhere), the `file:`/`#ref` URI grammar (`folder:` demoted to alias, the
invented `@ref` replaced by the standard fragment), and the toolchain (Java 25, Embabel 1.5.5,
GraalVM 25.6.5.1, Maven wrapper 3.10.2). The wave's own wiki half had landed inside the commit —
18 pages of path remaps (`skill-scripts` → `skill-scripts-js` and the new `-py` sibling), key
renames and default flips — and this pass verified that half rather than redid it, then covered
what it left.

Three pages were added, each grounded in a five-agent research fact sheet: [[admin-surface]],
[[skill-scripts-graalpy]] and [[copilotkit-surface]]. [[a2ui-surface]] was rewritten whole (the
Vite/Vue/CopilotKit stack, response-widget rendering, layout documents, the workbench shell,
WritesPane, the 28-name approved-components gate, RunProgressEvents, the golden fixtures, the
native-binary leg); [[tui-surface]] gained the shared theme and the declared-response section;
[[architecture]] redrew the module tree (20 leaves, six families); [[validation-codes]] gained the
three new `PRESENTATION_*` codes; [[agent-spec-format]] and [[agent-spec-model]] carry the
three-component `Presentation` record and `ResponseWidget`.

The corpus drift was then swept mechanically — every page's `source_paths` intersected with the
wave's 378 changed files — and the 25 drifted pages left after the first half were split into four
disjoint batches corrected in parallel. Studio: `StoragePane.vue` is deleted at HEAD and its
database-config role now lives in App.vue's fourth rail panel ("Settings" — Model layer / Storage
/ Price per step), the boot screen is `StartSplash.vue` (`view` defaults to `'start'`, three views
now), the Process workspace gained the docs-upload door (`POST /api/docs/upload`, four source
modes) and the builder no longer pins its target (BuildController reads `request.target()`).
Runtime surfaces: the a2a and cli pages name the shared key record; [[runtime-run]]'s `RunResult`
is seven components (`outputJson` added ahead of `presentation`); the script-engine switch has six
choices; [[native-binary]] re-measured (runtime-native-hints +109 lines for the wave's Tomcat/Jasper
entries, four probes on the binary.yml runtime leg including the admin listing curl).
Builder/spec: the wave's presentation checks shifted `AgentSpecValidator.java` ~18 lines and every
stale anchor on [[spec-references]] and [[agent-spec-model]] was re-verified at the new lines;
[[skill-output-target]]'s false "Author pane cannot select this target" claim was corrected — the
pane offers `skill` and BuildController routes it. Overviews: [[product-phase]]'s module table
grown to 20 leaves, [[what-is-embabel-smith]] to 29 POCs, [[what-the-pocs-prove]] gained the POC 29
row and (this pass) the POC 28 row — proven, live leg running a real agent; [[model-endpoint]]
repointed off the studio's deleted `rest/` package. Three pages verified OK and left untouched:
[[runtime-adapter]], [[model-calls-go-through-ai]], [[studio-compose-editor]].

Corpus state at the end: 60 pages, 814 `source_paths`, every one resolving at HEAD; no broken
wikilinks (the one hit is a grep regex inside a code span on [[build-tooling]], a known false
positive). One structural note for future passes: the landing squashed the wave's branch commits,
so hashes cited in older prose (`812ab7d0`, `ab28a90`, `2b16c27`, `033472cb`, and the checkpoint
`a9b74b06` itself) exist as objects but are not ancestors of HEAD's merge chain; they are kept as
history, not rewritten. Three repo defects were found and reported, not fixed (outside the wiki):
`README.md:225` still says "29 modules under `poc/` — the 28 numbered POCs" (should be 30/29 since
POC 29 landed), `pom.xml:19`'s `<description>` still says "Embabel 1.5.4" against the 1.5.5
property at `:22`, and the builder's `PublishTarget.parse` never gained the `file:` canonical
spelling that `SpecSource.parse` did — it accepts `folder:`/`git:` only. An unrelated uncommitted
`setup.sh` change in the tree (a `jinja-best-practices` rule added) was left untouched and excluded
from this commit. `last_commit` advanced to `c5b6db80`. -->

<!-- Full ingest 2026-12-13 (the bump-and-split wave; 15 commits since `4b031c07`, 414 files,
+22 482/−7 745). Four waves: the iteration-7 landing merge (`2b400653`, `246ab8ea` — `prod/`
becomes `modules/` of named families, the builder↔runtime ban in both directions, the two-minute
verify), the dependency bump wave (`57dbd1ab`, `2e3685f9`, `2b5afae3`, `703c6944`, with the
mutation-survivor kills `6193f137` and `1a8c75f3` — Embabel 1.5.5, GraalVM 25.6.5.1), the two
builder-tree structural moves (`812ab7d0` regenerated `builder-traced-hints` for the 1.5.5
classpath — the `ThinkingConfiguration` gap the bump's Anthropic catalog introduced; `5a6f6d0b`
split builder-cli into the builder-common library plus the CLI surface), and the container matrix
(`5b59cbf9` — one image per module: studio, runtime-a2a, runtime-a2ui). The path-remap pass had
already landed as `d569f55f`; this pass rewrote the bodies the remap could not catch.
[[architecture]]: twelve modules → 16 leaves under five families, the builder and runtime tree
diagrams redrawn for the split. [[native-binary]]: hint statistics re-measured (26 717 lines,
1 680 reflection entries, 3 568 resource globs; 157 test-named types, 141 with methods, 634 method
names), the agents-pack-rename-in-place narrative replaced by the `812ab7d0` regeneration story,
the `com.embabel.agent.skills.*` zero-hit claim replaced (38 entries present), the studio and a2ui
"nothing builds it" claims corrected (docker.yml builds all three images, probes included), and the
root-profile citations updated with the new `--exclude-config` buildArg. [[embabel-smith-builder]]:
the intro now describes the two-module split with a shorthand convention note, `BuildFlow.parse`
loses its `cli/` prefix, and every drifted citation re-verified at HEAD (BuildCommand +1 with the
injected-surface comment at :113-114, ExposedToolGroupsIT :45 and :59-60, AgentSpecValidator
PROMPT_MISSING :736 and defaultFrameworkTypes() :151-155, parity-agentic.sh :9/:95/:96 with the
per-action claim re-pointed at `docs/architecture/builder.md:650`, builder.md :414-415). The
per-input surface comment the old offered paragraph cited no longer exists in the script, so that
clause was rewritten around the comment the script does carry (:91-94). The user's own `a9b74b06`
(the connector part cap) updated [[embabel-smith-studio-storage]] itself and touches no cited file.
`last_commit` advanced to `a9b74b06`. -->

<!-- Full ingest 2026-12-12 (the extraction wave; 22 commits since `04c5c2b4`). The diff was ~1280
files — 132 added, 114 modified, 1 deleted, ~1040 renames — across four structural waves: the studio
feature packages and the first runtime-builder ban enforcement (`5cbc2aa3`, `0bead5c4`), the
family-prefix rename (`6871c402`, `f4c6630b`), the `embabel-smith-common` dissolution with the POCs
isolated onto `poc-support` (`5fc79033`…`26462fcb`, `79383818`), and the spec/skills family
extraction (`1617b4fc`, `1b45fdc2`); `62582867` refreshed the README's TODO lines and studio
screenshot. Three wiki passes had already landed inside those commits — the prefix wave's own sweep
in `6871c402`, the dissolution sweep `fcccbb7c`, the extraction sweep `7785b8fb` — so this pass
verified rather than rewrote, and found the corpus sound: all 731 `source_paths` across 57 pages
resolve at HEAD; the lint is clean — the only broken-link hits are dated entries in this log naming
pre-rename pages (history, kept), a grep regex inside a code span, and the deliberately bogus
`[[target]]` from the 2026-12-09 non-vacuity note; no orphans, no stale pages, no duplicate
headings. The content spot-checks land on HEAD: four CI workflows, the `docker/README.md:7`
one-build-stage citation, the 14-folders-hold-15-packs corpus count, the 28-POC count, and the
widened runtime-ban wording. One dependency of the wiki had broken under the extraction and was
fixed in `4b031c07`: `check-specs.sh` still resolved `modules/spec-format`, so
[[upstream-example-corpus]]'s run commands were dead until that commit. `last_commit` advanced to
`4b031c07`. -->

<!-- Full ingest 2026-12-11 (the iteration-7 restructure wave). The diff since `57f9580` was 1146 files:
1011 renames (951 R100, 60 non-R100), 46 modified, 81 added, 8 deleted. The repo restructure moved
`prod/` → `modules/` with nested aggregators (`builder/`, `runtime/`), renamed runtime-common, and split
docs into task-oriented folders. This pass verified all java/ts-file line citations across ~20+ pages
against HEAD and corrected stale package-path references: controllers cited under `rest/` actually live
in functional packages (`store/`, `extract/`, `compose/`, `status/`, `source/`, `run/`, `remote/`,
`skill/`, `build/`, `retrieve/`). Comment-hygiene sweeps condensed javadoc blocks shifting many
declarations upward; formatter auto-apply re-wrapped long comment lines. Fixed usePackFiles.ts function
lines, upload.ts, client.ts, SpaWebConfig.java, LoopPublishPolicy.java, ValidationToolGroup.java,
BuildCommand.java, PackSkills twin block, stageDescription brief assembly. All edits applied cleanly
after reading files first. No refusals; full coverage achieved. -->

<!-- Full ingest 2026-12-11 (the iteration-6 whole-corpus pass; the saved checkpoint `316d464` is
off-lineage — it sits on `poc/iteration-5_backup`, not an ancestor of HEAD — so the drift was
verified as a tree-diff over the whole corpus rather than an incremental log). Two facts shaped it:
the package rename (`com.embabel.smith` → `org.iromu.embabel.smith`, landed as `57f95804`) had
already been reconciled in the pages' source paths and inline citations by `244cd244`, and a
mechanical audit confirmed every page's `source_paths` resolve at HEAD — the few remaining inline
hits were abbreviated paths or immutable dated entries in this log. What was owed was content
coverage, and that is where the pass went.

Five pages were corrected for iteration-6 facts before the overview work: [[a2a-endpoint]] (the
README joined the sources; the agent-source default is `folder:./agent-specs`, resolving only from a
repo-root CWD), [[a2ui-surface]] (the same default correction, the `A2uiTheme`/`SmithPalette`
paragraph, the sources), [[embabel-smith-runtime]] (the `BridgeState` compact-constructor invariant,
the `JsonlTraceStore` null-record refusal and `TraceRecorder`'s positive excerpt limit, the two new
test names), [[agent-spec-model]] (the `AgentSpecWriterGoldenTest` byte-for-byte contract), and
[[cli-surface]] (the module README as a source and cited).

Three overview pages carried the gate drift. [[containers]] went from two images to three: the
Dockerfile's third target (`a2ui`), the compose file's fifth service (the same port-table shape,
18029 for the surface), the smoke script's re-anchored probe cites, and the CI leg rewritten —
docker.yml is manual-only (`workflow_dispatch`), its publish job is gated on a push event the
dispatch-only trigger never produces, and the a2ui target still sits outside the workflow.
[[native-binary]] lost its PR-trigger story: binary.yml is manual-only with the same comment, the
compiler cap is `-J-Xmx14g`, the native-profile cites moved to `pom.xml:137-160` and `:50-53`, and
the `make native` cite to `Makefile:120-121`. [[build-tooling]] gained the targets that had arrived
without it — `exports`, `run-tui` and `run-cli` (with the per-command JEP 472 flag, not a global
`JDK_JAVA_OPTIONS`) — the fourth workflow named for what it is (wiki-pages.yml, not docker.yml),
dependabot and its one gap (runtime-tui is in the reactor, `modules/pom.xml:41`, but missing from the
directory list), the three ArchUnit invariant tests and the golden-fixture test, and the compose
stack's five services; its binary.yml and docker.yml paragraphs were rewritten to the dispatch-only
truth.

One page was added: [[tui-surface]], the Tamboui 0.7.0 terminal surface — the fourth sibling over
the engine, no web layer and no port, the console refusal before Spring starts, the four screens,
the single-threaded daemon run executor with its null planner, the source-wide tier default, the
shared trace default and the console-free logback. Its facts were gathered from the module at HEAD —
the README as the map, the eight main classes and five test classes read directly — after an earlier
delegated fact sheet proved unreliable on one point, naming the test-pinned `folder:../../agent-specs`
as the committed default where the file says `folder:./agent-specs`; every number and default on the
page was re-verified against the tree before it was written.

Link integrity was checked corpus-wide: the only broken links are dated entries in this log that name
pre-rename page shapes — they are evidence about the past and stay as written. The checkpoint
advances to `57f95804` (HEAD, `poc/iteration-6`). -->

<!-- Drift sweep 2026-12-10 (the runtime-a2a module split, staged and uncommitted at HEAD `36cdd8e`):
the runtime stopped hosting the served surface and became the engine alone — the six
`org.iromu.embabel.smith.a2a` classes, the a2a/webmvc/servlet starters, the launcher, the native profile and
the A2A/platform ITs moved out to a new sibling `modules/embabel-smith-runtime-a2a`, whose launcher
`SmithA2aApplication` sets `embabel-smith.a2a.enabled` as it sets servlet mode; the studio lost
`embabel-agent-starter-a2a` and the webmvc starter from its classpath when their declarations moved
out of the runtime, shed `NoA2aEndpointIT` and `A2aEndpointWhenEnabledIT` in the same pass, and
answers no `/api/v1` path either — those routes had arrived transitively via the runtime's webmvc
starter. The
runtime module keeps no `<build>`, no profile, no exec jar and no launcher; `ResolvedToolGroupsIT`
stays in it at test scope with the coding addon, and `CodingToolGroupsOnThisBootIT` moved to
runtime-a2a with the served boot. Pages rewritten: [[a2a-endpoint]] (module identity, the Makefile's
install target, the webmvc dependency and `PlatformEndpointsIT` all re-attributed), [[embabel-smith-runtime]]
(intro, launcher, config-file and A2A sections), [[embabel-smith-studio-web]], [[native-binary]] (the opt-in is
the surface module's now; the CI leg packages `:embabel-smith-runtime-a2a`; the traced hints count
follows the dead `SmithRuntimeApplication` entry's removal), [[run-bounds-and-posture]] (the shutdown
keys live in the surface's own `application.yml`; the stale `application.yml` line citations dropped),
[[coding-tool-addon]], [[model-calls-go-through-ai]], [[skill-output-target]], [[trust-tiers]],
[[skill-scripts-graaljs]], and this index's §6. The docs half landed in the same working tree:
`docs/architecture/{modules,runtime,containers}.md`, both evidence pages, the three READMEs,
`docker/README.md`, `docs/guide/{operate-the-studio,run-a-pack}.md`, the Makefile's `run-a2a`,
`docker/Dockerfile` and `.github/workflows/binary.yml`. The dated entries below that recall
`SmithRuntimeApplication` or the studio serving `/a2a` were left as written — they are evidence about
the past, not drift. `last_commit` deliberately NOT advanced: the split is staged, not committed, so
the checkpoint stays at `316d464` until it lands. -->

<!-- Verification pass 2026-12-09 (second, same day; two commits since the Full pass above):
`6ea1c75` — the physical Test→IT split, 76 test files renamed onto failsafe's `*IT`, the live group
moved behind the `live` Maven profile, `make test`/`test-live`/`test-module` re-anchored to
`verify`, five runtime tests capping the data-binding retry ladder and the native-hints traces moved
to `verify` — carrying its own wiki half, 18 pages renamed and re-phrased inside the commit; and
`316d464` — three `docs/architecture/modules.md` corrections the Full pass had deferred while the
file was under edit: the POC count counts 28 modules not 26, the module map gains the shared
`embabel-smith-skill-scripts` row and a bullet naming the engine and both callers' switches, and the
evidence bullet stops crediting `ModelEndpointConfig` with the `openai.custom` binding it never
reads — the class detects the provider from the environment's endpoint variables, the binding is the
runtime `application.yml`'s.

The lead verified rather than rewrote. A corpus-wide sweep for the 76 old test names came back empty
across `.wiki` and `docs` — every `*Test`/`*IT` citation in the corpus resolves to a file that
exists — and the two-flag live form survives only as `docs/guide/quickstart.md`'s troubleshooting
entry explaining that it runs nothing. No page still claims a POC count; [[model-endpoint]] already attributes
`ModelEndpointConfig` to `smith-common` with the `openai.custom` feed named beside it;
[[architecture]] already lists the skill-scripts module and all 28 POCs. The Makefile and the root
pom were checked against the wiki's new wording and agree: `test` is `verify`, `test-live` is
`-Plive verify`, and the `live` profile clears `test.excludedGroups` and sets `test.groups=live`
together. The lint was reproduced ad hoc and came back clean — 55 pages, 738 wiki links, 0 dead
`source_paths`, 0 broken links, 0 orphans, 0 stale pages, 0 duplicate headings — after a sandbox
injection proved the checker non-vacuous: a bogus `[[target]]`, a bogus `source_paths` entry and a
repeated heading each fired and named the right page. The checkpoint advances to `316d464`. -->

<!-- Full ingest 2026-12-09 (100 tracked files across 25 commits since `aa3d77e`, six areas): the
A2UI surface, the shared skill-scripts module, the studio's import preview, the decker example, the
evidence and architecture docs. The checkpoint regime was the off-lineage one again: the saved
`last_commit` `152d1c5` is not an ancestor of HEAD, so the drift was computed as a tree diff from
`aa3d77e` — the point where the corpus last actually matched the tree — not from the saved
checkpoint. The 100-file diff was partitioned coverage-by-construction into six area manifests
(39/23/10/17/4/7 files), and the union was recomputed against live HEAD immediately before advancing
the checkpoint — empty in both directions, so the partition covered the drift exactly and HEAD had
not moved under the pass.

Four documentation agents over disjoint page sets, the lead keeping the index, the two overview
pages the modules land in ([[architecture]], [[product-phase]]) and the two runtime pages ([[embabel-smith-runtime]],
[[a2a-endpoint]]). One page added: [[a2ui-surface]], the product's browser UI — the declaration
riding the run result, the closed component set, the parity bar against the frozen POC fixtures, and
the native leg whose one reflection entry the image's own boot proved. Twenty-one pages corrected,
among them the two the drift hit hardest: the two skill-script pages, which now name the shared
`modules/embabel-smith-skill-scripts` module, the runtime's `graaljs` engine value and its fetch
allowlist, and the four call sites across two modules; and [[native-binary]], whose hint inventory
grew from five to seven — the studio's pair had been there uncounted, the opt-in is now four modules
wide, while `make native` and the CI workflow still build the builder's image and boot the runtime's
alone.

The pass refused three things. A page's illustrative example is not a catalog fact: the
presentation-declaration contract's example shape had been copied onto the catalog's one declaring
pack — `topic-brief` declares a bare `flow: detail` with no bindings, and the format page now keeps
the illustration and the catalog entry apart. A count with no command is a claim that rots: the
standing "about twenty" retired-docs references inside `poc/` are 40 across 27 files, and the index
now carries the grep that counts them. And a shared checkout's uncommitted edits are not the tree:
another session held in-flight edits to the Makefile, both poms, `modules.md`, the quickstart, the
poc-28 README and five runtime tests throughout the pass; every citation was checked against `HEAD`
via `git show`, never the worktree, and the three `modules.md` findings the docs-verification
fan-out owed are deferred until that refactor lands rather than absorbed. One of those in-flight
changes is a pending transition the pages deliberately do not describe: the live-test opt-in is being
converted to a `live` Maven profile, and the pages still state HEAD's two-flag form until that work
commits.

The decker leg ran the repo's own checker rather than reading it: `check-specs.sh` over
`examples/embabel` reports 17 packs, 0 invalid, decker valid with a plan from `UserInput` to
`SlideDeck` — the goal stops at the deck because upstream's deterministic GraphViz and Marp stages
have no prompt to stand on. Lint after: 55 files, 54 cross-linked pages, 736 wiki links, 713
`source_paths`, 0 broken links, 0 orphans, 0 stale, 0 dead paths, 0 duplicate headings. `last_commit`
advanced to `9034a22`. -->

<!-- Full ingest 2026-12-04 (609 tracked files across 168 commits since `e57bbbe`, six areas): the owed
full pass finally ran. Partitioned by area rather than by page — runtime + A2A, studio, builder + spec
format, skills, the example corpus and its packs, and CI/containers/docs — with every load-bearing claim
re-checked against `HEAD` before it reached a page, which is what caught the drift in the reports rather
than in the tree: `FlowValidator.goalOutputIssue` is at `:68` not `:69`, the Compose connection gate at
`useComposeCanvas.ts:63,67` not `:61,66`, `smith.studio.skills-dir` at `application.yml:72`, the
`provided` scope at `pom.xml:47`, `SHARED_REFERENCE_NAME` in `PackSkills.java:65` rather than
`PackReferences`, and `PackContentHasher` / `FolderSpecSource` in `embabel-smith-specsource` rather than
where two reports placed them. None of those was a wrong fact; all of them would have been wrong cites.

Two premise corrections mattered more than any single line. First, a checkpoint is not a last-touch date:
nine wiki commits post-date `e57bbbe`, so the `docs/NN` repath was already landed and the real drift sat
in the machinery pages — checking `git log <checkpoint>..HEAD -- .wiki` before assuming staleness is the
cheap version of this. Second, a repo-wide comment sweep is a documentation event. Pages that recorded
rot *inside* a comment go false when the comment is deleted, so a comment-only diff needs one grep pass
for pages quoting it; that is why [[build-tooling]] loses its paragraph about two stale cross-references
in `offline-verification.yml` — the comments it described are gone, and the workflow's scope is asserted
directly at `:3-4` now.

What the pass asserts: the runtime's servlet mode moved from its config file into the launcher
(`SmithRuntimeApplication.java:67-68`), so the A2A page's `web-application-type: none` sentence is now
true only of an embedder; budgets are enforced by `RunBounds.java:109` rather than by handing the platform
a `Budget` it does not read on 1.5.4; [[native-binary]]'s two exclusivity claims are obsolete, because the
runtime declares its own `native` profile and CI boots that binary and posts a real `message/send`; the
studio's prototype island is deleted and its header grew the file cluster; the validator is nine groups
with a severity split, not five; and a folder source aimed *at* a pack resolves to nothing.

Four pages added — [[upstream-example-corpus]], [[spec-references]], [[run-bounds-and-posture]],
[[coding-tool-addon]] — because each is a surface with no owner page rather than a paragraph in a wrong
one. `last_commit` moves to `152d1c5`: this is a full pass over every changed path since `e57bbbe`
(`docs/research/**` excluded by the index's own list), not a scoped one. Left deliberately: the ~20 dangling
`docs/NN` references inside `poc/`, which is frozen evidence and wants a ruling rather than a repaint.
-->
<!-- Scoped ingest 2026-12-03 (the studio frontend's workspace shell): what a reader sees when the studio
opens changed shape. At `HEAD` `App.vue` is still a `q-layout` sidebar app — `<q-layout view="hHh LpR fFf">`,
nav drawer, `q-page-container`, status footer, settings in `components/GlobalSettings.vue`. In the working
tree `src/App.vue` **is** the frame: fixed to the window, header crumbs for pack and agent, a Canvas ↔
Simplified switch, an icon rail opening one floating panel, a status bar; `components/WorkspaceShell.vue`
is reduced to a `display: contents` pass-through so pane markup renders unchanged, and `GlobalSettings.vue`
is deleted. Deep links survive because `router.ts` keeps all fifteen routes and marks two with
`meta.canvas`; any other matched route is floated over the canvas by `components/PaneSurface.vue`, which
supplies the `QLayout`/`QPageContainer` pair a `<q-page>` needs in `container` mode, so the pane scrolls in
its own box and Escape or close returns to the canvas. State has two owners: `composables/useWorkspace.ts`
(module-level reactive state plus the node/edge refs, shared across routes) and `composables/useStudioData.ts`
(every fetch behind an exported loader, so importing does no I/O), with pure vocabulary in
`workspace/model.ts`, the stored-pack DTO mapped in `workspace/graph.ts`, and one shared keyboard guard in
`workspace/keys.ts`. CSS order is load-bearing: `assets/tokens.css` is @imported by `global.css`, which
hoists it above global's rules, so anything that must outrank a global retune lives in `assets/shell.css`,
which `main.ts` imports last; the frame rules are prefixed with `.frame`, the class App.vue's root carries.
Honest accounting now on the
page: `/api/store/packs` + `/api/simulate` are real, `/api/run` real with a configured source, `/api/sources`
and `/api/skills` empty on a dev box, `/api/trust` enumerates nothing, and no DTO carries token or cost
counts so those readouts stay blank rather than becoming estimates. New page [[studio-workspace-shell]];
[[embabel-smith-studio-web]] (front-end section, chrome endpoints), [[studio-process-workspace]] (where the wizard
now renders), this page's Get Started browser bullet, module cross-refs and FAQ row, and `docs/architecture/studio.md`
plus its `docs/index.md` summary carry it. Two corrections to the brief this ingest was handed: there is no
repo-root `proto/` directory anywhere in history — the prototype is `modules/embabel-smith-studio/frontend/proto.html`
with `frontend/proto/`, added committed at `715ae30`, and there was never a `src/proto/`; and
`components/SimplifiedView.vue` never existed at the checkpoint or since — the committed simplified surface is
`components/SimplifiedPanel.vue`, new in the working tree. `last_commit` deliberately NOT advanced: the diff
since `e57bbbe` is 505 tracked files, of which 36 touch the frontend, and this pass covered the studio UI only
— the runtime/A2A commits, the new `embabel-smith-tools-coding` module, the `agent-specs/` packs and the
`smith-common` validator changes remain unprocessed. The arrangement itself is largely uncommitted, so treat
it as working-tree state until it lands. GitHub Pages re-publish remains OWED. -->

<!-- Targeted ingest 2026-12-02 (the studio's published-skill listing, one commit): `SkillController`
added `GET /api/skills`, which lists published skills through the builder's `PublishedSkillHost` from
the directory at `smith.studio.skills-dir` (`SMITH_STUDIO_SKILLS_DIR`, no default anywhere, so
unconfigured answers empty). Two pages carry it — [[embabel-smith-studio-web]] in the endpoint list,
[[studio-process-workspace]] beside Publish, where the panel shows them. Nothing loads a skill into a
flow, and the pack store and the skill list share no entries. `last_commit` stays at `e57bbbe`: this
ingest covered the studio's skill surface only, not everything changed since that checkpoint. -->

<!-- Scoped ingest 2026-12-01 (the `runtime-web-app` change — commits 38243d8 / c2ec179 / b269d55, HEAD
`e3602a8`): the runtime stopped being a command. `SmithRuntimeApplication.main` now sets
`spring.main.web-application-type=SERVLET` and `smith.a2a.enabled` (default `true`, `SMITH_A2A_ENABLED`
overrides) as system properties, reads no arguments, and boots a servlet host that stays up — so
`smith run` no longer exists anywhere. The runtime's `cli/` package (`SmithCommand`, `RunCommand`,
`CaseInsensitiveTrustTierConverter`) and `RunCommandTest` are deleted and the module declares no picocli;
the builder's `cli/SkillRunCommand` and its `smith build`/`blueprint`/`skill-run` are untouched.
`modules/embabel-smith-a2a-starter` is deleted — its classes (`RunBackedA2ARequestHandler`,
`SourceDerivedAgentCardHandler`, `SpecSourceSkills`, `A2aConfiguration`, `SmithA2aAutoConfiguration`,
`SmithA2aEnvironmentPostProcessor`) now live in package `org.iromu.embabel.smith.a2a` inside the runtime, which
declares `embabel-agent-starter-a2a`; the studio keeps A2A through its runtime dependency, gated on the
flag (`NoA2aEndpointIT` + `A2aEndpointWhenEnabledIT` both under `modules/embabel-smith-studio/src/test`,
present). The flag is a system property because Spring Boot's AOT pass decides `@ConditionalOnProperty`
/`@ConditionalOnWebApplication` at native-image build time, so no env var reopens a surface the build
closed; the upstream A2A auto-configuration is ungated, so the EPP's `AgentA2AAutoConfiguration`
exclusion (registered from the runtime jar's `spring.factories`, applied whether or not the surface is on)
is what keeps the library's Autonomy-backed `/a2a` off a host. Containers: `docker/docker-compose.yml` now
runs two long-lived services — `studio` (host 8080, `SMITH_STUDIO_PORT`) and `runtime` (host 18090,
`SMITH_RUNTIME_PORT`, healthcheck `GET /api/v1/platform-info`, `agent-specs/` mounted read-only) — plus
`demo` as a one-shot and `postgres` behind the `storage` profile; the runner image ships `bin/runtime` and
`bin/builder`, and `docker/smith-runner.sh`'s `agents` leg posts `POST $SMITH_RUNTIME_URL/a2a` and scores
whether a JSON-RPC envelope came back. `make run-a2a` boots the runtime, not the studio.
`.github/workflows/native-image.yml` builds and boots the runtime binary and posts a `message/send`.
Pages touched: [[a2a-endpoint]] (module identity, run instructions, the opt-in trap, and every dead
`a2a-starter` `source_path`), [[embabel-smith-runtime]] (the CLI section rewritten as the served surface; the
"third door" section; `RunCommand`/`RunCommandTest` references; `source_paths`), [[architecture]],
[[product-phase]], [[build-tooling]] (the `run-a2a` row), [[what-the-pocs-prove]], [[embabel-smith-studio-web]],
[[trust-tiers]], [[skill-output-target]], [[skill-scripts-graaljs]], [[embabel-smith-builder]],
[[model-calls-go-through-ai]], and this page's §5, §6 and FAQ rows. The dated POC-result records and
historical ingest notes that recall a launcher or the starter existing were left as written — they are
evidence about the past, not drift. `last_commit` deliberately NOT advanced: the diff since `e57bbbe` is
347 tracked files, and this pass covered only the runtime-web-app change's drift, not the rest (the
studio/frontend commits, the new `embabel-smith-tools-coding` tests, the `agent-specs/` packs, and the
`smith-common` validator changes are unprocessed). GitHub Pages re-publish remains OWED. -->

<!-- Incremental ingest 2026-11-26 (b): the agents-pack rename at `e57bbbe`. Drift since `9c5ce18` is 54
tracked files — `77a2b98`'s README rewrite plus one vocabulary commit that renamed the multi-agent
artifact: `ProcessSpec` and its `Process*` satellites to `AgentsPack*`, four methods, 21 files moved on
disk. Twenty of 47 pages carried drifted `source_paths`; three passes over disjoint page sets read the
sources at HEAD and corrected names, moved paths and line citations. Beyond the rename the pass fixed four
things that had drifted on their own: five citations in `spec-security-scanning.md` (the scanner file is
byte-identical between the checkpoint and HEAD, so those predate this commit), a `mvn -q verify` CI claim
in `model-endpoint.md` for a Makefile target that does not exist, an off-by-a-column hint recount in
`native-binary.md` (92 `*Test` types, 88 carrying a method list, 47 naming test methods verbatim), and the
second dangling pointer `19e87da`'s README move left in `build-tooling.md`. Names that did NOT move, and
are not drift: `process.yml` with its `process`/`version`/`agents` keys, the `@LlmTool` tool name
`validateProcess` with the `process` role and `processJson` argument, `AgentsPack.process()`,
`ProcessStore`, `ProcessExtractor`, and POC 24's own `gencmp.ProcessSpec`. Lint: 525 `source_paths` with
0 dead, 0 orphan pages, 0 pages carrying `status: "stale"`, 0 duplicate headings; the single link the
checker flags is a shell regex inside a fenced block in `build-tooling.md`, not a wikilink. `last_commit`
advances because the changed set was processed in full, not scoped. GitHub Pages re-publish remains OWED
(`BLOCKERS.md` §1) and was not attempted.

<!-- Full ingest 2026-11-26: 164 tracked files across 6 commits since `f96ecbe`, partitioned four ways
across disjoint page sets — the builder's flow and skill surfaces, the runtime with its script hosts and
the A2A surface, the seven overview pages, and the concept/risk tail — this page held by the pass itself.
Twenty-one pages rewritten, none added: 47 files, 46 cross-linked pages. What the diff *falsified*, not
merely added to. (1) `19e87da` folded the OpenSpec planning trees into `docs/` and deleted them, which
turned every `openspec/...` citation into a dead path. At HEAD `openspec/` holds `config.yaml` and two
`.gitkeep` placeholders, [[product-phase]] owns that account, and no page cites the trees any more. The
`design D1`–`D8` labels those trees defined are the residue this pass could not repoint: the rules they
name now live in `docs/architecture/modules.md` §Cross-cutting invariants and the per-area pages, so the labels
used below and in eight pages read as historical numbering, not as a lookup. (2) `9c5ce18` made
`README.md` an overview and moved its run book, which falsified the three pages that pointed at it for
detail: the module table is gone, so `docs/architecture/modules.md` is the module map — [[architecture]] and
[[product-phase]] now say the README carries only prose, and [[getting-started]] sends the per-POC run
commands to `docs/research/04-poc-run-results.md` §Re-run and the build entry points to `docs/05`. (3) `740d5a6` took
the conversational voice out of five `docs/` pages and changed no behaviour; `0e30d09` is a lockfile
refresh; `b973e91` and `54da618` are the previous ingest. Two findings this pass recorded and did not
fix, both repo-side: `run-loop.sh:8,26` still points at the README section `9c5ce18` deleted, and
`docs/evidence/backlog.md:459,471` cite a design D2 in a tree no longer in the repo. Lint after the ingest: 47
pages, 0 broken links, 0 orphans, 0 stale, 0 dead `source_paths`, 0 duplicate headings. GitHub Pages
re-publish is OWED: `wiki-pages.yml` fires on pushes to the default branch touching `.wiki/**`, and these
edits are on `poc/iteration-3`. -->

<!-- Full ingest 2026-11-25: 190 tracked files and 28 commits since `2457aab`, partitioned four ways across
disjoint page sets — the skill scripts and their JavaScript surface, the A2A starter with the native route
and the studio host, the builder's pack placement and flow surface, and the docs slice with the
overview/concept tail — this page and [[architecture]] held by the pass itself. Eighteen pages touched, one
added: 47 now. What the diff *falsified*, not merely added to. (1) The published skill folder has a host:
`skill/PublishedSkillHost` points Embabel's `withLocalSkills` at the folder `publish` wrote and
`cli/SkillRunCommand` is the route that attaches it to a call, so the absence [[skill-scripts-graaljs]]
recorded is closed rather than half-filled. A script tool is also now *offered* to a model, proven offline,
which retires the UNPROVEN sentence that ended [[skill-output-target]]:
`skill/PublishedSkillHostModelCallIT` puts `smith_published_skills_…` in the first request's tool list and
the script's own stdout in the follow-up, and `skill/EvalRunnerScriptArmTest` does the same on the with-skill
eval arm. (2) The durable statement arrived: `docs/architecture/skill-scripts.md` and the promoted
`skill-script-hosting` spec (four requirements), with `builder-skill-script-host` archived the same
day. Planning counts are now 25 specs / 20 archived / **0 open**, so [[what-the-pocs-prove]] no longer has a
change open repo-wide and [[product-phase]]'s tally moved. (3) A skill pack ships inside `modules/` for the first
time — `modules/embabel-smith-builder/src/main/resources/skills/skill-card-generator/`, three `scripts/*.js`
behind `references/` and `evals/` (`49a0298`) — which is what makes the two-host portability question live
rather than hypothetical. (4) The builder's pack address settled everywhere: all six packs sit under
`src/main/resources/specs/`, the pack-driving generators call `builderPack()` over
`builder/core/BuilderPackPaths` into `smith-common/io/SpecFolders.classpath` (classpath, then
`smith.specs.dir`/`SMITH_SPECS_DIR`, then `specs/` beside the program) instead of holding a `Path.of`
constant, the native build ships them beside the image (`pack-specs-beside-binary` → `target/specs`, asserted
by `.github/workflows/native-image.yml`), and even POC 27's `selfimprove/outerloop/BuilderPacks.PACK_ROOT`
names the new path. The two full-ingest notes below that assert HEAD has no `src/main/resources/specs/`, no
`BuilderPackPaths` and no `SpecFolders`, and that `poc-27` still points at the directory the packs left, are
history from here, not drift. (5) The loop-rewrites-the-deployed-copy consequence closed:
`builder/improve/BuilderPackSurface` with `BuiltPacksMatchTheSourceTest`, the studio's improve source
defaulting to it. (6) The A2A surface is a starter library hosted by the studio with no launcher anywhere;
`a9ab38b` fixed the last stale module name, which sat in `NoA2aEndpointIT`'s javadoc, and the starter's
`EnvironmentPostProcessor` carries two different precedences — the Embabel `AgentA2AAutoConfiguration`
exclusion contributed always, the servlet-plus-18090 defaults only under the flag and with `addLast`.
(7) `scripts/native.sh` defaults to GraalVM `25.0.2` with sdkman's rolling `25-graalce` as the hints-script
candidate, and `native-image.yml` pins the same `GRAAL_VERSION`. New page: [[skill-script-javascript]] — the
surface both hosts give a script, the four budgets, and the nine rules that follow. Unmeasured, and the pages
say so: a live A2A run through the surface, and a native image for the starter. Found and not touched:
`docs/architecture/skill-scripts.md`'s engine arm of its both-host check runs a `Harness.java` that is
committed nowhere — the committed engine-arm check is `skill/script/SkillCardGeneratorScriptsTest`. Dated
notes below are superseded rather than rewritten, including the launcher sentences, which recall a module
that existed when they were written. Lint: 47 pages, 0 broken links over 583 refs (the single grep hit is a
`grep -cE` bracket expression inside a code span in [[build-tooling]]), 0 orphans once this page lists the new
one, 0 duplicate headings, and 0 dead `source_paths` of 530 at HEAD. `last_commit` advances to `f96ecbe` —
this is a whole-tree pass, not a delta. GitHub Pages re-publish remains OWED: it needs a push to `main` or a
`workflow_dispatch`, and a push needs the user's word. -->

<!-- Targeted ingest 2026-11-25 (the A2A rename, two commits, superseding the note below): `58f9075`
renamed `modules/embabel-smith-runtime-a2a` to `modules/embabel-smith-a2a-starter` — directory, artifactId and
`org.iromu.embabel.smith.runtime.a2a` to `org.iromu.embabel.smith.a2a`, the FQCNs in `AutoConfiguration.imports` and
`spring.factories` moved with them — and deleted `modules/embabel-smith-a2a-launcher` outright, a starter
that needs a launcher to be used having not finished its job. `2ad0962` is the docs pass that carries the
settled wording (`docs/architecture/modules.md`, `docs/architecture/runtime.md`, the `runtime-a2a` spec), quoted rather
than re-derived. The host is now `modules/embabel-smith-studio`, which declares the starter in its own pom,
and `make run-a2a` starts that studio with `smith.a2a.enabled=true`, `SPRING_PROFILES_ACTIVE=a2a` — a
profile with no config file, keeping the default `local` profile and its Docker Postgres out of a surface
needing no database — and `SERVER_PORT`, 18090 by default because the studio's own `application.yml`
resolves `${SERVER_PORT:8080}`. What the launcher supplied now comes from `SmithA2aEnvironmentPostProcessor`:
the Embabel library's `AgentA2AAutoConfiguration` exclusion is contributed always, and only when the flag
is `true` does one source add servlet mode and the `18090` default, added with `addLast` — deliberately the
lowest precedence — so the host's own files, `SERVER_PORT` and `SPRING_APPLICATION_JSON` all outrank it and
a host whose own file says `none` keeps `none`. Who can host it is forced rather than chosen: the starter's
`A2aConfiguration`, `RunBackedA2ARequestHandler` and `SpecSourceSkills` import `AgentSpecRunService`,
`TrustTier`, `TrustTierPolicy` and `JsonlTraceStore` from the runtime, so a runtime-to-starter edge is a
Maven cycle no scope hides, and the CLI boots non-web, closes its context and exits anyway. The spec's
SHALL therefore reads that no process exposes an endpoint unless the surface is explicitly enabled there,
the studio guarded both ways by `NoA2aEndpointIT` and `A2aEndpointWhenEnabledIT`. Unchanged: five
operations over protocol 0.3, the trust-tier gate, the trace record, and the unauthenticated
local-development posture. Measured: 52 starter, 83 runtime and 113 studio tests, 0 failures, and
`SMITH_A2A_SOURCE=… make run-a2a` booted Tomcat on 18090 and answered the card route 200 with
`protocolVersion 0.3.0` and skills from the configured source. Not measured: a live A2A run through the
surface, and a native image for the starter. Pages touched: [[a2a-endpoint]] (its `source_paths` named the
old module and both launcher files, the trap that made a launcher's own `application.yml` the servlet-mode
statement, the run instructions), [[architecture]] and [[product-phase]] (module listings with a launcher
in them), [[build-tooling]] (the `run-a2a` row), [[embabel-smith-runtime]] (the third-door sentence),
[[skill-scripts-graaljs]] (one dead path) and this page's §6 and FAQ row. The capability
`runtime-a2a` keeps its name, as do the dated notes below that recall the launcher
existing. Lint: 46 pages, 0 broken links, 0 orphans, 0 duplicate headings, and 482 `source_paths`
entries across the wiki all resolve at HEAD — 0 dead, including the 85 on the seven pages touched (the
note below counted four dead directory entries elsewhere; none remains now). `last_commit` deliberately
NOT advanced; `updated_at` moves to today because the pages changed. GitHub Pages re-publish remains
OWED — it needs a push, and a push needs the user's word. -->

<!-- Targeted ingest 2026-11-25 (the A2A split, two commits): the pack-address pages were repointed
earlier today (`c2280bd`) and the A2A split landed underneath that, so the launcher wording is repointed
here rather than rewritten. `d437722` made `modules/embabel-smith-runtime-a2a` a starter library and moved
the servlet host out to the new `modules/embabel-smith-a2a-launcher`. The library registers
`SmithA2aAutoConfiguration` through `META-INF/spring/…AutoConfiguration.imports`, conditional on the A2A
classes, a servlet web application and `smith.a2a.enabled=true` with no `matchIfMissing` — so depending
on it opens no endpoint and no port, and the launcher is the only place that flag is set. The
system-property story the pages carried went with the module that carried it: the launcher states servlet
mode, `port: ${SERVER_PORT:18090}` and the flag in its own `application.yml`, the file Boot finds first
for that candidate — the distinction that lets a launcher make that choice and forbids a library from
making it (`docs/architecture/modules.md` states it; quoted here, not re-derived). A library cannot say
`@SpringBootApplication(exclude = …)`, so `SmithA2aEnvironmentPostProcessor`, registered in that module's
`spring.factories`, appends the Embabel library's `AgentA2AAutoConfiguration` to
`spring.autoconfigure.exclude`, which keeps the ambiguous `/a2a` card mapping closed even in a host that
never opted in. `make run-a2a` now targets the launcher. Unchanged: `modules/embabel-smith-runtime` still
boots non-web and opens no port, the studio still serves no A2A (`NoA2aEndpointIT` passes), and the
surface is still five operations over protocol 0.3. Measured: the enabled launcher answers the card route
200 with `protocolVersion 0.3.0` and skills from the configured source; with the flag off the registrar
logs zero endpoints and both the card route and `POST /a2a` answer 404. Not measured: a live A2A run
through the launcher, and a native image for it. Pages touched: [[a2a-endpoint]] (two `source_paths`
naming files `d437722` deleted, and the trap that had `main()` forcing servlet mode), [[build-tooling]]
(the `run-a2a` row's `-pl` path), [[embabel-smith-runtime]] (the third-door sentence), [[architecture]] and
[[product-phase]] (module listings with no launcher in them). Lint: 46 pages, 0 broken links over 558
refs — the one grep hit is a regex inside a code span — and 0 dead `source_paths` across the five pages
touched; 4 remain elsewhere, all directory entries predating this pass. `last_commit` deliberately NOT
advanced; `updated_at` moves to today because the pages changed. GitHub Pages re-publish remains OWED —
it needs a push, and a push needs the user's word. -->

<!-- Targeted ingest 2026-11-24 (fourth pass, same change, the leg the note below left open): the execution
claim now has a deterministic proof, so it no longer rests on a live endpoint.
`skill/PublishedSkillHostModelCallIT` boots the builder context against a stub OpenAI-compatible endpoint
on a loopback port, publishes a scripted skill through the real `FolderPublisher`, and answers the first
request with a call for the script tool. Embabel's own loop then dispatches into the engine with no test
invoking a tool by hand, and the assertion is the script's stdout arriving in the follow-up request — which
is what makes it a dispatch test rather than a listing one. Shown non-vacuous the same way as the pair:
script the call for a tool that does not exist and the follow-up carries a refusal naming the real one, so
the stdout assertion fails. That leg also surfaced a naming fact the listing pages had stated one half
short. A script tool's own name is the unsanitized skill-plus-filebase join, but that is not the name a
model is offered: a reference-carrying call puts the *reference's* sanitized name in front of the whole
join, so the shipped form is `smith_published_skills_cold-store-goods-receipt_check-temperature`. The
listing tests never saw the prefix because they read `Skills.tools()` before any naming strategy runs. So
the join has two halves with different hygiene, and a body that names the tool literally is wrong for any
hyphenated skill for a second reason on top of the unsanitized segment. Pages touched:
[[skill-output-target]] (that paragraph), [[skill-scripts-graaljs]] (its coverage list, now four tests on
the reader's half), [[trust-tiers]] (the sentence that delegated the name), `docs/evidence/backlog.md`. Lint:
46 pages, 0 broken links, 0 orphans, 0 duplicate headings, 0 dead `source_paths`. One lint scare of the pass
belonged to another commit: `d437722` moved the A2A servlet host into a launcher module and left
[[a2a-endpoint]] naming `runtime-a2a`'s application class and `application.yml` — two paths dead at HEAD,
with the repoint sitting uncommitted in this checkout rather than written by this pass. `last_commit` deliberately
NOT advanced. GitHub Pages re-publish remains OWED — it needs a push and a push needs the user's word. -->

<!-- Targeted ingest 2026-11-24 (third pass, one change): `builder-skill-script-host` landed the reader's
half of the skill-script seam, and the pages that recorded the absence were repointed rather than deleted —
the same shape as the `2b16c27` correction two notes below, one half further along. What is now true: two
callers reach `Skills.withScriptExecutionEngine` in `modules/` main, both behind
`smith.builder.skill-scripts.enabled` and off by default. `skill/SkillScriptHost` (build-internal, the
with-skill eval arm) is the one the note below recorded. `skill/PublishedSkillHost` is new: it points
Embabel's own `withLocalSkills` at the directory `publish` wrote — the real folder, not a re-derived copy —
attaches an engine only when the launcher's bean provider offered one, and names each folder the loader
refused together with its reason instead of leaving that in the loader's log. `cli/SkillRunCommand`
(`smith skill-run --skill-dir <dir> <request>`) is the one route that attaches it to a model call, so a
published script does execute in `modules/`, on that route. `SmithBuilderApplication` resolves the engine once
and hands the same value to `build` and `skill-run`; `SmithBuilderScriptEngineWiringTest` boots that
configuration rather than the bean and asserts the pair, and was shown not to pass vacuously by installing
an unconditional engine, which fails both of its tests. What did NOT close, and the pages say it rather
than implying otherwise: the A2A card still publishes `io.a2a.spec.AgentSkill` entries that describe rather
than load, a `smith run` is offered nothing a published folder holds, and with the switch off a published
script is still a file nothing executes. One tier statement did move — `scanSkill` now *reports*
`T3_PARTNER` for a skill that ships JavaScript where it reported `T1_COMMUNITY` for every skill, scriptless
or not, the scriptless skill being the control that still reads `T1_COMMUNITY` — and a tier is a set of
tool-group role names while a script declares none, so that number is the scanner's report and never a gate
on execution. The native half produced the pass's only measurement rather than a restatement, and it took
three images to get. An image with the `skills.spec` entry and nothing else now loads the published folder
and prints `skills loaded: <name>` — the error the note below recorded is closed — and dies one frame later
at `Unresolved class: com.embabel.agent.skills.Skills`, because `Skills.tools()` hands the reference to
`MethodToolFactory.fromInstance`, which enumerates its declared members over `KClass.memberScope`; and
before either of those, the same image rejected `--skill-dir` outright, because `addSubcommand` is a
compile-time call so `smith skill-run` registered and then showed a usage line with no options at all,
picocli having seen no `@Option` or `@Parameters` field. With all three entries the binary loads the folder,
answers the request and exits 0 with **0** `Unresolved class` lines — on `25-graalce` (GraalVM CE 25+37),
not the CI-pinned `25.0.2`, and with no engine inside it: its own loader says `script execution is not yet
supported`, which is the AOT freeze behaving as documented rather than a new gap. A callable script tool
inside an image stays unmeasured. `builder-native-hints` is 76 lines.
Pages touched: [[trust-tiers]] (the caller paragraph and the tier sentence), [[embabel-smith-builder]] (§Skill
scripts, and the subcommand count, now two), [[native-binary]] (hint inventory and the skill-path
paragraph), [[skill-output-target]] (its runtime sentence is still true and now says which module it
means), [[skill-scripts-graaljs]] (three new prod test classes, and the mutation that proves the pair).
Lint: 46 pages, 0 broken links over 548 refs, 0 orphans, 0 stale, 0 duplicate headings, and
0 dead `source_paths` at HEAD — the nine the pass first counted were the files this change
adds, and the code commit put them on HEAD before this note landed. `last_commit`
deliberately NOT advanced — this pass covered one change's delta, not the tree. GitHub
Pages re-publish remains OWED and was not attempted: it needs a push, and a push needs the user's word. -->

<!-- Targeted ingest 2026-11-24 (second pass, two commits): the pack move that the pass below left as a
watch item has landed, so its four pack-address pages are repointed. `e04ac04` took
`embabel-agent-starter-a2a` out of `modules/embabel-smith-runtime/pom.xml`, which restores the split the
`runtime-a2a` spec, `modules/embabel-smith-runtime-a2a/pom.xml` and the root pom's own comments already
claimed — that starter is declared by `embabel-smith-runtime-a2a` alone, and it had been reaching
`embabel-smith-studio` through the runtime, where its auto-configuration would have registered `/a2a` on
the studio; `NoA2aEndpointIT` is the guard and it passes. `8ce59c4` moved the six builder packs to
`modules/embabel-smith-builder/src/main/resources/specs/` and replaced each generator's `Path.of` constant
with `core/BuilderPackPaths.directory(<pack>)` over `smith-common`'s `SpecFolders.classpath`, so the launch
directory no longer decides whether a pack loads. The classpath move was ruled *intended*, not an
overreach: the scorer boundary survives as a directory rule (`prompts/` is the referee, `specs/` the mutable
surface) rather than a class-membership rule, which is what [[product-phase]] and [[embabel-smith-builder]] now say.
Three consequences stay open rather than settled, and are recorded as open in `docs/evidence/backlog.md`: the
`smith` binary route, because a native image's flat resource set is one `SpecFolders.classpath` refuses
rather than guesses at; the built-copy-vs-source-tree split an improvement loop now straddles; and
`poc-27`'s `outerloop/BuilderPacks.PACK_ROOT`, which still names the directory the packs left and is frozen
`poc/` evidence rather than a consumer to update. `last_commit` deliberately not advanced — this pass
covered the pack address and the runtime boundary, not the tree. GitHub Pages re-publish remains OWED. -->

<!-- Full ingest 2026-11-24: 128 tracked files and 107 commits since `80ec309`, partitioned four ways —
the builder's flow and tool surface, the skill target and its scripts, the docs plus the eight newly
promoted specs, and the live-measurement delta since the last page-touching commit. Fourteen pages
refreshed, none added: still 46. What the diff *falsified*, not merely added to. (1) The agentic and
harness routes are no longer UNPROVEN for want of a run — six agentic attempts and two harness arms are on
record, none printing a verdict line, so the 2-of-3 bar was missed as **not measured** rather than as a
measured negative, and `--flow java` stays default *not* because a divergence was observed
(`docs/architecture/builder.md`, [[embabel-smith-builder]]). (2) What the parity columns mean is now on the page, because each
of the four was being over-read: `answered` is an action-level line, `spent` is a line count over two
patterns, `offered` does not settle a decline, and `called` could not match a snake_case name before
`19df658` ([[build-tooling]]). (3) `BuildCommand` takes `(platform, ai, surface)` plus a four-argument
script-engine overload, the `newService` cite moved to `:172`, six `ToolGroup` beans resolve the seven roles
with upstream `math` as the control, and **`--flow` is inert under `--target skill`** — `SkillBuildResult`
carries no flow, so a skill build prints no `flow:` line. (4) The skill half filled in: publishing now
writes `scripts/*.js` and the content hash covers them, stage 7's `scanSkill` reads them as code under
`SCRIPT_HOST_ACCESS`/`SCRIPT_NETWORK`/`SCRIPT_PATH_ESCAPE`, and a new `references` stage refuses a skill
whose body names a file the folder does not carry — *after* the eval arms were paid for
([[skill-output-target]], [[spec-security-scanning]]). (5) The `modules/` absence that [[trust-tiers]] recorded
is now half-filled: exactly one caller reaches `Skills.withScriptExecutionEngine`, it is build-internal, and
nothing reads a published folder. (6) The native result is a control-run correction: the switch-**OFF**
image completes the whole skill path and prints a verdict, only the switch-**ON** one dies on
`Unresolved class: SkillDefinition`, so the gap is one bean and not the native skill route — and
`builder-native-hints` is 43 lines, not 22, now that `BuildCommand.flow` and its converter are registered
([[native-binary]]). (7) Six packs, three wired, three naming the `{"json": …}` envelope; the pack flow's
validator call now goes through the run memo (`BuilderPackTools.java:117`), which is what retracted
[[builder-pipeline]]'s "repeats are not deduped". (8) The promoted `process-to-skill-seam` is implemented
and offline-tested but **has no caller** — `SkillBrief` appears in zero JVM sources and `--target skill`
still takes prose ([[skill-generation]]); and of the promoted `builder-agentic-flow` hygiene rules, two are
validator-checkable and the no-`BackgroundMessage` one is **not**, because that type is on the validator's
framework list and only `BuilderAgentSpecPackTest` holds it. Planning counts moved to 24 specs / 19
archived / 1 open. Lint clean: 46 pages, 0 broken links, 0 orphans, 0 stale, 0 duplicate headings, 0 dead
`source_paths` at HEAD — the checker is a script under `.qwen/tmp/` (the skill ships only an export), and
its non-vacuity was proved against a control page that it flagged on all three failure classes. Two things
this pass could not verify from the tree: what a model actually does on the two new routes, which is
endpoint-bound, and whether a script tool is ever *offered*, which is unmeasured rather than answered no.
Method note worth repeating: HEAD moved twice mid-ingest (`fcac3ca` → `2457aab`) and five other sessions
were live in this checkout, so a move of the builder's six packs into `src/main/resources/specs/` sat
**staged and uncommitted** throughout — and it is still staged as this note is written. HEAD has no
`src/main/resources/specs/`, no `core/BuilderPackPaths` and no `SpecFolders`; each pack-driving generator
still names its pack with `Path.of("builder-agent-specs", <pack>)`, and its javadoc says outright that
nothing resolves the packs against the classpath because the mutable packs deliberately live outside
`src/main/resources`. `docs/evidence/backlog.md` describes the move only inside that same uncommitted edit. So
the pages keep HEAD's path and the move is a watch item, not a documented behaviour: when it lands, the
pack-address sentences in [[embabel-smith-builder]], [[generation-approaches]], [[product-phase]] and
[[what-the-pocs-prove]] are the ones to repoint. Found and not touched (repo-side, outside this wiki):
`examples/README.md:87` and `examples/parity-agentic.sh:12` still cite the `builder-executes-its-own-packs`
change folder, now archived; `BLOCKERS.md` §1 still counts 45 pages; and
`builder-skill-script-host`'s `proposal.md` links a folder that moved and calls
`skill-script-execution` an open delta though it is promoted. GitHub Pages re-publish remains OWED
(`BLOCKERS.md` §1 — the latest `wiki-pages.yml` run is still `45057831350`, a failure, and the last deploy
that served was 2026-11-16), so the published site still carries several of the absences these fourteen
pages just retracted. -->

<!-- Full ingest 2026-11-22 (the second today): 120 tracked files changed since the previous
`last_commit` — PR #5 (documents in, gated versioned packs out), the six OpenSpec changes archived and
promoted the same day, and one "update" commit that folded in the then-dirty files. `last_commit` advances
to 80ec309. Eleven pages were refreshed and one added. What the diff *falsified* rather than merely added
to: the build report names no flow at all (`BuildResult` had no flow field then; only the
`--flow pack --technique embabel` refusal printed one), so a run was attributable only to what was typed —
and that unimplemented delta requirement is what kept `builder-executes-its-own-packs` open until the
harness flow's report line closed it (see the 2026-11-23 harness ingest below); `--flow pack`
still spends Java-issued calls, because `newService` wires the process generator regardless of flow; the
pack path then resolved CWD-relative from the module directory and never off the classpath, and that is
still the shipped state at today's HEAD — `modules/embabel-smith-builder/builder-agent-specs/` addressed by a
`Path.of` constant per generator, with a classpath move for it staged and uncommitted somewhere else in
this checkout rather than in any commit this note describes; publishing a held
name **adds a version** (prose: `docs/architecture/spec-sources.md` §Publishing plus the promoted
`publish-versioning` spec — the wiki's folder-collision bullet understated it); `--technique` is read
before the target dispatch, so a skill build refuses `pack`+`embabel` too; `run-a2a` is no longer the only
target omitting `$(POC_FLAG)`; the Vite dev proxy now targets 8080, not 18080; POC 27's four headroom
tasks sit *beside* the frozen six because ten tasks declare 6600 s against a 5400 s ceiling; and the
planning counts moved to 16 specs / 15 archived / 2 open. `overview/native-binary.md` is new — the
native-image CI had no page at all, and the traced hints it commits carry 99 `*Test` types, 89 of them
with verbatim test-method names. Two claims were already retracted upstream and the pages now say so:
`docs/10` retracts "no candidate changes what `smith build` does", and `docs/08`'s new pack-flow section
closed the last docs gap in `poc27-improves-builder-agentspecs`. Lint clean: 46 pages, 0 broken links, 0
orphans, 0 stale, 0 dead `source_paths`. Found and not touched: `AGENTS.md` and `docs/index.md` still say
44 wiki pages, and `README.md:98` does not list `make native`. HEAD moved twice mid-ingest (d28e6a0 →
80ec309); recomputing coverage against live HEAD is what surfaced the three files no survey had seen.
Republish to GitHub Pages remains OWED — `wiki-pages.yml` fires on pushes to `main` touching `.wiki/**`,
this work sits on `poc/iteration-3`, and the repo does not push by default. -->

<!-- Scoped ingest 2026-11-22 (the studio's Retrieve and Remote panes): two OpenSpec changes landed the
last two POC-only panes — `studio-retrieval-curation` and `studio-remote-bridges`. This ingest is scoped
to what they shipped, so `last_commit` is deliberately unchanged: 30 of the 40 files changed since it
belong to the builder's pack flow and the POC 27 work, not to these panes.
[[embabel-smith-studio-web]] gained "Retrieve and Remote: two panes whose logic lives elsewhere" for the parts no
controller shows — the curation rules are POC 18's two (`retrieval/RetrievalCuration.java` drops a
`retired` pack and halves a `degraded` one, then re-orders, because a halved score can sink below the pack
that had ranked under it); scoring sits behind a one-method `SpecScorer` seam with `LexicalScorer` the only
implementation that ships; the ranking, entry-shaping and curation arithmetic all live in the *builder's*
`retrieval/` package and `RetrieveController` holds none of it; and a request names a bridge rather than
supplying an address, which is what keeps `/remote` from being an open proxy. One backlog claim needed
correcting against the code: `docs/evidence/backlog.md` says "every response names the active scorer", but
`dto/RetrieveResponse.java` documents that field as null on failure, so the page says every *successful*
response does. [[embabel-smith-runtime]] gained the four remote shape classes in its `source_paths` plus the two
settings that are fixed rather than configured (3 s to connect, 10 s for the request) and why a
`ConnectException`'s own name is the reason kept. Lint after the edit: 45 pages, 0 broken cross-links, 0
orphans, 0 stale, 0 `source_paths` that do not exist. Republish to GitHub Pages is still owed — it needs a
push, and this repo does not push. -->

<!-- Scoped ingest 2026-11-22 (the builder's pack flow): `smith build` gained `--flow java|pack`, so the
builder's own `builder-spec-one-shot` pack can issue the single generation call — `cli/BuildFlow` plus the
one branch in `BuildCommand.generators()`, with `--flow pack --technique embabel` refused before any model
call.
[[embabel-smith-builder]] gained a "The pack flow" section for the three facts that are not visible from the flag:
the goal output arrives as a property map that `eval/AgentSpecInvokerFactory` must read the bound string
out of (the crash class that made the pack flow build nothing on 2026-11-22), the reply envelope
`builder-spec-one-shot/steps/draftAgentSpec.yml` states because nothing validates prose about output shape,
and the re-measured live verdict — pack builds 1 of 3 against java 2 of 3, so the flip's decision stands
and the flow stays non-default. Its falsified clause ("the other two blueprint inputs are being
re-measured") was replaced with the landed numbers, and this page gained the §7 envelope rule and an §8
row. `last_commit` is deliberately NOT advanced: 62 tracked files changed since it and this pass covered
the builder's pack-flow surface only, not POC 27's new headroom tasks, its README reframe, or the
studio→builder test moves. Lint clean: 45 pages, 0 broken links, 0 orphans, 0 stale, 0 dead source paths.
GitHub Pages re-publish remains OWED and was not attempted here. -->

<!-- Scoped ingest 2026-11-23 (the builder's agentic tool surface): the `builder-agentic-tool-surface`
change made the builder's deterministic capabilities callable and put its own pack behind a flag that runs
them — `--flow agentic`, the `builder-agentic-blueprint` pack, and five new `ToolGroup` beans
(`blueprint`, `library`, `security`, `traces`, `process`) beside the existing `validate`.
[[embabel-smith-builder]] gained "The agentic flow" for the four facts not visible from the flag: the resolved role
set with the 62 upstream tool classes that reach nothing, the three load-bearing properties (the driver
chooses what is read, every result capped, an identical repeat answered once), the rule that says what is
excluded is a verdict, a write, a model call or the referee, and the fact that the deterministic checks are
now forced in Java between model calls because on one measured run the step was offered the validator and
declined it. [[trust-tiers]] carries the vocabulary decision: the allowlists are deliberately unchanged, so
every builder role lands at `T4_PLATFORM`, and backed-ness is proved against a booted registry rather than
by a tier. Three clauses this change falsified were rewritten rather than left standing: `AgentsPackValidationTool`
"carried by no registered group", "the tree now has two" `ToolGroup` beans (seven now), and the `--flow pack`
measurement's "repeats on an unchanged draft are not deduped" (every tool body now goes through the memo, the
validator's included). Two other negative claims were re-counted against the tree rather than trusted:
`docs/evidence/backlog.md`'s envelope gap now reads two packs of five with the greps that say so, and its
single-own-property count is eight of twenty-one. `last_commit` is deliberately NOT advanced: this pass
covered the builder's agentic surface, not the rest of the tree. Lint after the edit: 45 pages, 0 broken
cross-links, 0 dead `source_paths` in the two pages touched. GitHub Pages re-publish remains OWED
(`BLOCKERS.md`) and was not attempted. Everything about what a model does on the new route is UNPROVEN —
nothing here ran against an endpoint, and the native image was not rebuilt. -->

<!-- Scoped ingest 2026-11-23 (the builder as an agent harness): the `builder-as-agent-harness` change
added the fourth build flow — `--flow harness`, the `builder-harness` pack (three steps: survey
the document roots, decide what to read next, draft) and `eval/HarnessAgentSpecGenerator`, which extends
the agentic driver instead of restating the forcing loop, so the re-ask ceiling, the identical-call memo and
the per-build window clearing remain one implementation. The four-flow count is corrected wherever three
were asserted: `docs/architecture/builder.md`'s flow table gained the row, this page and `[[embabel-smith-builder]]` name all
four, and `examples/` describes the arm rather than one arm; neither README names the flow list, so neither
needed an edit. [[embabel-smith-builder]] gained "The harness flow" for the facts not visible from the flag: the
cursor-versus-corpus distinction, and the handover that did **not** move —
`cli/BuildCommand.resolveDescription()` still assembles the corpus under this flow because the multi-agent
candidate consumes it, so the change's spec scenario was narrowed to the claim that holds and
`docs/evidence/backlog.md` carries the dual-candidate cost of the rest — the gate-list asymmetry on an invalid
draft (java logs `[generate, validate]`, harness `[generate]`, same stage named, same refusal), and that
`examples/parity-agentic.sh` now takes the arm as `SMITH_PARITY_FLOW` with the java arm's 2-of-3 bar and its
answered / spent / offered / called columns intact. Two claims this change falsified were rewritten rather
than left standing: §The pack flow's "nothing in the transcript names the flow that ran" — `BuildResult`
carries the flow now and `report()` prints it, which is the clause that had kept
`builder-executes-its-own-packs` open — and §The builder's own packs' five packs, which are six with three
wired. Everything about what a model does on the new route is UNPROVEN: nothing ran against an endpoint, the
parity script was not executed, and the native image was not rebuilt. `last_commit` is deliberately NOT
advanced — this pass covered the builder's flow surface and the example scripts, not the rest of the tree.
Lint after the edit: 46 pages, 0 broken cross-links, 0 duplicate headings in the pages touched, 0 dead
`source_paths` in the two pages touched. GitHub Pages re-publish remains OWED (`BLOCKERS.md` §1: a Pages
environment rule refuses the deploy even from `main`, which no commit can change) and was not attempted. -->

<!-- Scoped ingest 2026-11-23 (the harness change's documentation tail): §6.1's three pages, closed on the
two pages that were still open. `docs/architecture/builder.md` §`skill` now says a published folder can carry
`scripts/*.js`, that stage 7's `security/AgentSpecSecurityScanner.scanSkill` reads them as code under three
CRITICAL codes (`SCRIPT_HOST_ACCESS`, `SCRIPT_NETWORK`, `SCRIPT_PATH_ESCAPE`, evidence naming the file), and
that execution is dormant: the engine is a bean behind `smith.builder.skill-scripts.enabled`, off by
default, and `modules/` main assembles no `Skills` to hand it to — the only `com.embabel.agent.skills` imports
outside `skill/script/` are in tests. It also states what `--flow harness` cannot reach: its three steps
declare only `blueprint`, `library`, `validate` and `security`, `list_docs`/`read_doc` are that
`blueprint` group's own tools, and no builder registration hands a step a write, a shell or a network call.
`docs/evidence/backlog.md` gained §Builder — skill scripts with the two deliberate openings: the host that would
run a published script (both of design D8's routes retired; `runtime-a2a/SpecSourceSkills` publishes
`io.a2a.spec.AgentSkill` card entries rather than loading a folder), and the script scan sitting at stage 7,
so a skill whose script was never publishable still pays for the eval arms first. `docs/architecture/self-improvement-loop.md`
needed nothing: its mutable/immutable split already names the scorer prompts as classpath resources under
`skill/ScorerPromptBoundaryTest`. [[trust-tiers]] gained `builder-harness`'s three steps beside the two
drafting steps and the agentic pack — the same four roles, so the page's conclusion is untouched: none of
the six names is in an allowlist and every builder pack still reads `T4_PLATFORM` through T4's `*`. Neither
README needed an edit (§6.3). Lint after the edit came from two passes, and the numbers below say which
produced them. The `git-wiki` project skill does document a lint — `.agents/skills/git-wiki/SKILL.md`
§Lint, six checks — but it is a procedure written down, not a command: the skill ships one script
(`scripts/export-wiki-bundle.mjs`, a bundle export with no lint mode), `.agents/` is gitignored at
`.gitignore:1` so `git ls-files | grep git-wiki` finds nothing, and `make` has no wiki target
(help/build/test/test-live/test-module/lint/checkstyle/checkstyle-module/module/native/clean/install/
setup — `make lint` is Checkstyle). Four of its six checks are mechanical and were run: 0 broken
cross-links over 46 files with 514 link references parsed; 0 orphan pages other than this index, which is
the map rather than a page on it; 0 pages carrying `status: "stale"` (all 46 read `active`); and the
coverage check reports 122 files changed since `last_commit` `80ec309`, which is precisely why a scoped
pass does not advance it. Its two judgement checks — contradictions between pages, and concepts named
across several pages that lack a page of their own — were not run, so nothing here claims them. The second
pass is an ad hoc checker written for the two checks the skill's list omits: 0 dead `source_paths` of 432
parsed, and 0 duplicate headings, with its non-vacuity confirmed against a control page it flagged for all
three failure kinds. GitHub Pages
re-publish remains OWED (`BLOCKERS.md` §1) and was not attempted; `last_commit` is deliberately NOT
advanced. -->

<!-- Scoped ingest 2026-11-23 (the builder-side skill-script host, and the shipped sentence it falsified):
`2b16c27` put `skill/SkillScriptHost` into `modules/embabel-smith-builder` main, and that made this page's
first limit — "Nothing in `modules/` calls `Skills.withScriptExecutionEngine` yet, so a published script is
today a file nothing executes" — false the moment it landed. The correction is the half-filled one, not a
deletion, because the caller is narrower than the sentence it replaces: the host does call it
(`SkillScriptHost.java:90-91`, `withLocalSkills(root())` then `withScriptExecutionEngine(engine)` against a
folder it writes under a temporary directory), the engine bean stays behind `smith.builder.skill-scripts.enabled`
and off by default, and the only consumer is the skill *under build*'s with-skill eval arm — `EvalRunner.java:116`
builds the reference once per run and the two arms differ only by whether it is attached. Nothing reads a
*published* folder: `runtime-a2a/SpecSourceSkills` publishes `io.a2a.spec.AgentSkill` card entries rather than
loading one, so the seam design D8 leaves open is still open. Where the statement lived and where it went:
this page at `c389607`, refreshed for the harness run by `a04eef0`; `docs/architecture/builder.md` §`skill` at
`5bb81a8`; `docs/evidence/backlog.md` §Builder — skill scripts at `6157d39` and `59290f8`; the mutable-surface
paragraph of `docs/architecture/self-improvement-loop.md`. The guard that came in with the host is
`skill/SkillFileReferences`, called at `SkillBuilderService.java:302` and blocking the build at `:304` with
`blocked("references", …)` — it exists because Embabel's reader refuses a whole skill over a dangling file
reference and logs the reason on the reader's side, out of the builder's view. Lint after the edit: 46 pages,
0 broken cross-links, 0 duplicate headings in the pages touched, 0 dead `source_paths`. GitHub Pages
re-publish remains OWED (`BLOCKERS.md` §1: a Pages environment rule refuses the deploy even from `main`, which
no commit can change) and was not attempted here — which is precisely why the *published* page can still carry
the absence while every tracked page says the half-filled truth. `last_commit` is deliberately NOT advanced:
this pass covered the skill-script host's claim and this index, not the rest of the tree. -->

<!-- Full ingest 2026-11-22: every tracked file changed since the previous `last_commit` (1311 of them
at this HEAD) was partitioned and surveyed — builder (305), studio (194), runtime + build/CI (86),
docs/POC evidence (717), root (5) — and 24 pages were refreshed against the code. What moved: the
runtime gained a retired-pack gate, per-run model pinning and a remote-action client; the builder gained
`--docs`/`--extract`, `smith blueprint`, validators exposed as `@LlmTool`s, its own packs (under
`builder-agent-specs/`), and the improvement engine (`builder/improve/`); the studio's loop now only
drives that engine; `ModelEndpointConfig` detects three providers, not one; CI exists
(`offline-verification.yml`) and runs the Makefile targets, not `mvn -q verify`; the groupId is now
`org.iromu.embabel.smith`; POC 27 landed with a *not proven* verdict. All seven dead path
references were repointed to `docs/`, since the planning trees were consolidated on 2026-11-15 and the
nine specs now in `docs/` were promoted by the 2026-11-21 archives. Lint clean: 45 pages,
0 broken links, 0 orphans, 0 dead source paths. GitHub Pages re-publish remains OWED: `wiki-pages.yml`
fires on pushes to `main` touching `.wiki/**`, and these edits sit on `poc/iteration-2` — until they
merge, https://iromu.github.io/embabel-smith/ still shows the pre-A2A wiki (`gh workflow run` is the
alternative). Known code/doc drift this ingest found but did not touch: `docs/architecture/runtime.md` still
places the `TraceStore` SPI in the runtime module, `docs/evidence/backlog.md:14` claims the nine promoted
specs restate rules `docs/` already states (two do not), `modules/embabel-smith-runtime-a2a/README.md:67`
claims the card and the run gate cannot disagree (the card is not lifecycle-aware), `LoopService`'s
javadoc links a `SelfImprovementLoop` class that no longer exists, and `offline-verification.yml`'s
header says four `@Tag("live")` tests where the tree has nine. -->

<!-- Scoped ingest 2026-11-21: the self-improvement engine moved from `studio/improve` into
`builder/improve`, so [[embabel-smith-studio]] and [[embabel-smith-builder]] were repointed and the module map below
corrected. `last_commit` is again deliberately NOT advanced — the full ingest is still owed, and the
GitHub Pages re-publish this file already records as owed is still owed. -->

<!-- Scoped ingests 2026-11-19: the A2A surface ([[a2a-endpoint]], [[embabel-smith-runtime]], [[build-tooling]],
[[model-calls-go-through-ai]]) and the skill `inspect` gate ([[skill-output-target]], [[embabel-smith-builder]]).
`last_commit` is deliberately NOT advanced — 1083 tracked files changed since it, so a full ingest is
still owed and the rest of these pages are unrefreshed since 2026-11-15. Lint ran clean (45 pages, 0
broken links, 0 orphans, 0 stale). GitHub Pages re-publish is OWED: `wiki-pages.yml` fires on pushes to
`main` touching `.wiki/**`, and these edits are on `poc/iteration-2`, so until they merge the site at
https://iromu.github.io/embabel-smith/ still shows the pre-A2A wiki (manual `gh workflow run` is the
alternative). -->

<!-- Scoped edit 2026-11-20: [[embabel-smith-studio-storage]] — the `packs` table's key is `(name, version)`,
not the bare name, and `PacksKeyMigration` re-keys a deployed name-keyed table at bind time.
`last_commit` again deliberately NOT advanced. Lint re-ran clean over all 45 pages (0 broken links, 0
orphans, 0 stale). GitHub Pages re-publish is still OWED for the same reason. -->
