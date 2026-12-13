# Package audit — feature-oriented organisation (2026-12-11)

The gap: the AGENTS.md rule says avoid organising Java packages exclusively by technical
layer and prefer feature-oriented packages with clear boundaries. One module broke it.

Status: CLOSED for the violation that mattered. The studio's `rest/` + `rest/dto/` layer
split was restructured into feature packages on 2026-12-11 (113 files moved; see the
"Resolution" section below). The `storage/entity` + `storage/repository` directories were
deliberately retained, not overlooked — see the resolution for why.

The check that confirms it is closed: `modules/embabel-smith-studio/src/main/java` no
longer contains a `rest/` or `rest/dto/` directory, and its top-level packages are
feature-named (`build`, `compose`, `run`, …). `storage/entity` and `storage/repository`
remain by decision.

Scope: `modules/**` and `embabel-smith-common`. POCs (`poc/**`) are frozen evidence and
are out of scope.

## Verdict

One module violates the rule: **`embabel-smith-studio`**. Every other module is already
feature-oriented. The studio's violation is concentrated in two layer-shaped package
families — `rest/` (+ `rest/dto/`) and `storage/` (+ `storage/entity/`,
`storage/repository/`).

## Module-by-module

| Module | Packages | Organisation | Verdict |
| --- | --- | --- | --- |
| `embabel-smith-common` | `config`, `io`, `model`, `samples`, `theme`, `trace`, `validation` | Feature names (`trace`, `validation`, `io` are capability families, not layers) | Compliant |
| `embabel-smith-builder` | `blueprint`, `cli`, `core`, `eval`, `improve`, `lifecycle`, `publish`, `retrieval`, `security`, `skill`, `skill.script`, `tools` | Every subpackage is a feature. `core` is a broad "generation" feature, not a layer. | Compliant |
| `embabel-smith-skillevaluator` | `model`, `spi`, `util`, `validator` | `validator` is a feature (static validation); `model`/`spi`/`util` are supporting families. Borderline but the dominant shape is feature. | Compliant |
| `embabel-smith-skill-scripts` | `skill.script` | Single feature package. | Compliant |
| `embabel-smith-specsource` | (flat) | One feature package. | Compliant |
| `embabel-smith-tools-coding` | `tools.coding` | One feature package. | Compliant |
| `embabel-smith-runtime-common` | `core`, `guardrails`, `remote`, `trace` | Feature names. | Compliant |
| `embabel-smith-runtime-a2a` / `-a2ui` / `-cli` / `-tui` | single package each | One surface feature per module. | Compliant |
| **`embabel-smith-studio`** | `config`, `generate`, `loop`, **`rest`, `rest.dto`**, **`storage`, `storage.entity`, `storage.repository`**, `store` | **Layer-shaped**: `rest` = web layer, `rest.dto` = transfer-object layer, `storage.entity` = entity layer, `storage.repository` = repository layer. | **Violation** |

## The studio violation in detail

### `rest/` + `rest/dto/` — web layer + transfer-object layer

~25 controllers sit in `rest/` and ~55 records in `rest/dto/`, organised purely as
"the web tier" and "the transfer-object tier". Each controller is already named for its
feature (`BuildController`, `ComposeController`, `RunController`, `TraceController`,
`SecurityController`, `SkillController`, `SourceController`, `ModelsController`,
`RemoteController`, `RetrieveController`, `ExtractController`, `ImproveController`,
`TrustController`, `PackUploadController`, `StatusController`, `StoreController`,
`EvalController`, `GenerateController`, `SimulateController`, `DiscoverController`,
`AgentsPackController`, `CostSettingsController`, `StorageSettingsController`), and each
DTO is named for the feature it carries. The layer packages add nothing — they only
separate a controller from its own request/response types.

### `storage/` + `storage/entity/` + `storage/repository/` — persistence layer

Entities in `storage/entity/`, Spring Data repositories in `storage/repository/`, and the
JPA-backed `JpaTraceStore` + storage-settings services in `storage/`. This is the classic
entity/repository layer split.

### Why the rest of the studio is fine

`config`, `generate`, `loop`, `store` are feature- or component-named and do not form a
layer family on their own. `loop` (LoopService/LoopScheduler) and `store`
(ProcessStore/PackSkillFiles) are behaviour packages. They are not part of the violation,
though a feature reorganisation may choose to fold them into the feature they serve.

## Cross-feature DTOs (the one design decision a split must settle)

Most DTOs are used by exactly one controller. The genuinely shared ones, with the primary
owner that a "colocate under the primary feature" ruling would pick:

| DTO | Used by | Primary feature (suggested home) |
| --- | --- | --- |
| `PackInfo` | SourceController, RetrieveController, SourceService | `source` (retrieve imports it) |
| `ScanInfo`, `SecurityFinding` | SecurityController, BuildResponse, CandidateInfo | `security` |
| `LifecycleInfo`, `PublishInfo` | ComposeController, BuildResponse | `compose` |
| `TraceInfo` | TraceController, CandidateInfo | `trace` |
| `StorageSettingsResponse` | StorageSettingsController, CostSettingsResponse | `settings` (settings) |
| `SourceInfo` | SourceController, SourceService | `source` |

Everything else maps 1:1 to its controller and moves with it.

## What a restructure would touch (if approved)

- ~25 controllers + ~55 DTOs + backing services move from `studio/rest[/dto]` into
  per-feature packages (`studio/build`, `studio/compose`, `studio/run`, `studio/trace`,
  `studio/security`, `studio/storage`, `studio/skill`, `studio/source`, `studio/models`,
  `studio/remote`, `studio/retrieve`, `studio/extract`, `studio/improve`, `studio/trust`,
  `studio/status`, plus the store/pack-import and settings controllers).
- `storage/entity` + `storage/repository` fold into the `storage` feature package (or a
  `storage/persistence` sub-package if the entity/repository distinction is judged to
  carry a real internal boundary — it is a judgment call, not a rule violation).
- ~244 import references across studio main + test sources.
- The studio test tree mirrors the main tree (`rest/*ControllerTest`, `storage/*`,
  `store/*`, `loop/*`, `improve/*`, `config/*`) and moves with it.
- **No frontend change**: DTOs are the JSON wire contract; moving the Java package does
  not change field names, so `frontend/src/api/client.ts` and `types.ts` are unaffected.
- **No ArchUnit breakage**: `StudioArchitectureTest` asserts only a dependency-direction
  rule (no `java.net.http`), not package-layer rules.

## Recommendation

Restructure `embabel-smith-studio` into feature packages. It is the only violation, the
feature boundaries are already legible from the controller/DTO names, and the move is
backend-only with no wire-contract or architecture-test risk. The one decision to make
up front is the cross-feature DTO placement (table above) and whether `storage` keeps an
internal `persistence` split or flattens.

## Resolution (2026-12-11)

The restructure landed. 113 files moved via `git mv` into 16 feature packages — `build`,
`compose`, `run`, `trace`, `security`, `skill`, `source`, `models`, `remote`, `retrieve`,
`extract`, `improve` (which absorbed `loop/`), `trust`, `status`, `store` (which absorbed
the seven store-family REST controllers), and `settings`. The `rest/` and `rest/dto/`
directories are gone from the main tree; the test tree mirrors it, retaining a test-only
`rest/` package for the two cross-feature wire-contract fixtures (`DtoFixtureTest`,
`RestTestFixtures`). Cross-feature DTOs were colocated under their primary feature as the
audit table proposed. Verified: `test-compile` green, 30 unit-test classes / 219 tests /
0 failures, and no `studio.rest` reference remains in main sources.

The moves and the content rewrites landed in two commits: the wiki-ingest session's
`22f8ad1b` swept the 113 renames in as pure renames (old contents), and the follow-up
commit carries the package-declaration and import rewrites that make them compile.

**`storage/entity` + `storage/repository` were retained, not moved.** The audit flagged
them as a layer split, but `StorageBinding.create()` hardcodes
`setPackagesToScan("org.iromu.embabel.smith.studio.storage.entity")` — moving the entity
package is a silent runtime failure (it compiles green, then Hibernate scans an empty
package and finds zero entities). They are a genuine internal persistence boundary within
the `storage` feature rather than the top-level technical-layer organisation the rule
targets, so keeping them is the correct reading, not a leftover.

**One follow-on is tracked in the backlog:** the studio's committed generated artifact
`studio-traced-hints/reachability-metadata.json` still names the pre-move `studio/rest`,
`studio/rest/dto` and `studio/loop` packages. It is tracing output, corrected by re-running
the studio trace before the next native or container build, not by editing it.
