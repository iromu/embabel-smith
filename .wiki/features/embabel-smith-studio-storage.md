---
title: "The embabel-smith studio's durable storage: Postgres, hot-swap, and pluggable traces"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageContext.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageBinding.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageMode.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageMigration.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageSettingsService.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/SpecsKeyMigration.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/storage/SpecsKeyMigrationTest.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/storage/SpecsKeyMigrationPostgresIT.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/storage/StorageContextTest.java"
  - "modules/studio/src/main/resources/application-local.sample.yaml"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/entity/AgentSpecEntity.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/entity/MultiAgentSpecEntity.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/StorageSettings.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/JpaTraceStore.java"
  - "modules/trace/src/main/java/org/iromu/embabel/smith/trace/TraceStore.java"
  - "modules/trace/src/main/java/org/iromu/embabel/smith/trace/TraceRecord.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/trace/JsonlTraceStore.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/ProcessStore.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/AgentSpecSkillFiles.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/storage/entity/AgentSpecFileEntity.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/settings/StorageSettingsController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/settings/StorageMigrateRequest.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/settings/StorageMigrateResponse.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/settings/StorageStatusResponse.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/settings/StorageSettingsControllerTest.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/StoreController.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/store/StoreControllerTest.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/store/MultiAgentSpecControllerTest.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/AgentSpecUploadController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/MultiAgentSpecController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/StoredSpecInfo.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/SpecValidation.java"
  - "modules/studio/src/main/resources/application.yml"
  - "modules/studio/frontend/src/App.vue"
  - "modules/studio/frontend/src/api/client.ts"
  - "Makefile"
  - "docker/docker-compose-infra.yml"
updated_at: "2026-12-21"
---

# The embabel-smith studio's durable storage

The studio ([[embabel-smith-studio]], [[embabel-smith-studio-web]]) used to keep saved specifications, the discovery
history, and run traces as local files. This change moves them to a **Postgres database** that the
user points at from the UI — while the app still **boots and stays usable with no database at all**.
Everything JPA-related is built **programmatically** and **hot-swapped** on rebind; nothing is a
Spring-managed bean, so a rebind never orphans live beans.

## Booting with no database

`EmbabelSmithStudioApplication` excludes the datasource and Spring-Data-JPA auto-configurations, so no
`DataSource` / `EntityManagerFactory` / repository bean is ever created by Spring. Startup
resolution, in order: the persisted settings document → the `embabel-smith.studio.storage.url` property (the
test profile / env) → **unbound**. A configured-but-unreachable database at startup no longer leaves the
context unbound — it binds the **H2 fallback** below. The context stays unbound only when nothing is
configured, or when even the fallback file cannot be bound. When unbound, listing operations return
empty and mutations/loads report a clear **"storage not configured"** error
(`StorageNotConfiguredException`).

## The H2 fallback and the migration out

The fallback trigger is **startup only** — there is no mid-run failover. When the configured endpoint
is unreachable at startup, `StorageContext.startup()` binds a **file-backed H2** at
`jdbc:h2:<storage-dir>/fallback` (user `sa`, empty password) — the file lives beside the settings
document and outlives the process, so data written while the endpoint is down is still there to
migrate after a restart. The context tracks a `StorageMode` — `unbound`, `external` or
`fallback-h2` (`storage/StorageMode.java`) — plus the startup failure's message, and
`GET /api/storage-status` reports mode, bound endpoint and reason
(`settings/StorageStatusResponse.java`). The shell carries a warning strip (`.dbwarn`,
`App.vue:103`) between the header and the stage while the fallback answers, naming the failure and
offering to open Settings ([[studio-workspace-shell]]), and the splash's database line names the
fallback — "H2 fallback — configured database unreachable" — instead of claiming "connected".

`POST /api/storage-migrate` (`settings/StorageSettingsController.java:63`) copies the data out: it
stages a binding of the target, runs `storage/StorageMigration.copy` through it, and only then
rebinds and **persists the target as the configured endpoint**. A target that cannot be reached or
filled keeps the previous binding and mode. The copy covers all five tables and serves both
hand-overs — the H2-fallback hand-over and an external-to-external copy: the natural-key tables
(`specifications`, `spec_files`, `multi_agent_specs`) merge as stored, a row the target already holds at the same
key being replaced, while the identity-keyed tables (`discovery_history`, `traces`) are copied as
fresh rows so the target's own sequences stay authoritative. The source keeps its own copy — an H2
target is a snapshot, even a backup — and the old fallback file stays on disk unless deleted. The
Settings panel's Storage group shows a **Migrate data** subsection while any database is bound
(`App.vue:231`). The module's `h2` dependency moved from test to runtime scope for this
(`modules/studio/pom.xml`).

## The hot-swappable binding

`StorageContext` owns the bindings and the trace backend. A `StorageBinding` is one database: a
Hikari pool, a programmatically built `LocalContainerEntityManagerFactoryBean` (scanning the entity
package, `hbm2ddl.auto=update`), the repository proxies (via `JpaRepositoryFactory` on a shared
`EntityManager`), and a `TransactionTemplate` — every repository call runs inside it, because
non-Spring-managed repositories have no `@Transactional` interceptor. `StorageBinding.create()`
runs a `SELECT 1` **before** anything is returned; if the endpoint is unreachable it tears down the
partially built resources and throws, so the caller keeps its previous binding.

Rebind is an **atomic swap**: the new binding is verified, swapped into the `volatile` field, and
the previous binding is destroyed (pool closed, EMF destroyed). `@PreDestroy` closes everything on
shutdown. There is a **second, independent binding** for the separate-database trace option; a
separate trace DB that is unreachable keeps the previous trace backend rather than failing the main
rebind.

**Entities** (portable column types only — long text is `SqlTypes.LONGVARCHAR`, *not* `@Lob`, which
would map to Postgres' non-portable `oid` large-object type): `specifications` (**`(name, version)` primary
key**, so every version of a specification is its own row; denormalized goal/steps/saved_at, content = the
`AgentSpec` as JSON; a bare name read back means that specification's highest version, compared in Java rather
than in a query — see [[embabel-smith-studio]] and `docs/reference/spec-sources.md`), `multi_agent_specs`
(one row per saved multi-agent specification — `name`, `version`, denormalized `agent_count` and `saved_at`, the
specification as JSON), `discovery_history`, `traces` (the scalar fields of a run trace; per-step records as a
JSON array in `steps_json`), and `spec_files` (**`(specification name, path within the specification)` primary key**,
`LONGVARCHAR` content): the text files a specification carries in its `skills/` folders, captured at import
through `store/AgentSpecSkillFiles` so the SKILL box can edit them and the simulate dry-run can restore
them under a rewritten copy ([[studio-process-workspace]]).

`hbm2ddl.auto=update` adds tables and columns but never re-keys a primary key, so a studio deployed
before the composite key would come up with a name-keyed table under an entity expecting two key
columns. `storage/SpecsKeyMigration` runs at bind time, **before** the entity-manager factory is
built: it reads the key through JDBC metadata and, when it is not `(name, version)`, adds the column,
backfills each row from the version its own stored `content` declares (default `1.0.0`), and replaces
the key. Rows are never dropped.

## The Settings panel and storage settings

The routed Storage pane (`/storage`) is gone; its database-config role lives in the shell's
**Settings** rail panel (`App.vue`), grouped Model layer / Storage / Price per step.
`GET /api/storage-settings` returns the persisted document (or the defaults); `PUT` accepts the
panel's flat form (endpoint/user/password + trace backend), **validates the connection, rebinds live
on success, and persists the settings** — on an unreachable endpoint it returns the failure and the
previous working binding stays in effect. The Storage group pre-fills from the stored settings
through `loadStorage`/`saveStorage` against `/api/storage-settings` (`App.vue`;
`api/client.ts`'s `getStorageSettings`/`saveStorageSettings`) and shows the connection-failure
message in place; `GET /api/storage-status` and `POST /api/storage-migrate` (above) live in the same
controller. The settings live as a local JSON document at `~/.embabel-smith/studio/storage.json`
(mode 0600) — they cannot live in the database they configure.

## The specification store API

The durable store surface is **thirteen routes over three controllers**, and all of them go through
`ProcessStore`. `store/StoreController.java` holds nine:

- `POST /api/store/agent-specs` — save an assembled specification; `GET /api/store/agent-specs` — list what is stored
  (name + goal + step summary); `GET /api/store/agent-specs/{name}` — load one back as JSON.
- `GET /api/store/specs` — the store's **one listing of both kinds side by side**: every saved agent
  spec and multi-agent specification, each entry carrying the goal name, step count, agent count and skill count
  derived from the stored content (`store/StoredSpecInfo.java`; `ProcessStore.listSpecs` reads the
  highest version per name and skips a row whose content no longer parses). The welcome dialog and
  the header's open menu read that one list ([[embabel-smith-studio-web]]).
- `GET /api/store/agent-specs/{name}/download` — materialize the stored specification with the shared
  `AgentSpecWriter` and return it as a **zip**.
- `POST /api/store/agent-specs/import` (body: a filesystem path) — read a valid agent-spec directory into
  the database.
- `GET /api/store/agent-specs/{name}/skill-files` and `PUT /api/store/agent-specs/{name}/skill-files` — read and
  save one of the specification's stored `skills/` text files; the PUT refuses any path that is not relative
  under `skills/` (`:237`).
- `GET /api/store/discoveries` — the discovery history.

The upload route, `POST /api/store/agent-specs/upload`, is in its own controller,
`store/AgentSpecUploadController.java:56`, because it takes a different shape of input: a folder picked in the
browser arrives as **one multipart part per file, each named by its path inside the folder**, which the
path-taking import route cannot carry. Its request is `files` plus an optional `prefix`, it refuses more
than `MAX_FILES = 400` (`:41`), and a request the container refuses to parse — a part over the size
limit, or more parts than the connector accepts — never reaches the method: Spring 7 resolves the
multipart body before handler mapping, so the rejection surfaces as Spring's own `413` and the
controller's `@ExceptionHandler(MultipartException.class)` (`:107`) never sees a parsing failure. The
client side is `api/client.ts`'s `uploadSpecFiles` (`:256`), and the form it posts comes from
`workspace/upload.ts:23` (`buildUploadForm`). Both **import** routes also capture the specification's `skills/`
text files with `store/AgentSpecSkillFiles.capture` as they store them (`StoreController.java:205`,
`AgentSpecUploadController.java:255`), best-effort: a capture failure is logged, never fails the import.

Nothing reaches the upload route from a pick in the browser until the user confirms: the toolbar's
folder pick opens an import preview first, and only its Import button posts the parts
([[studio-workspace-shell]]).

The three multi-agent specification routes — `GET /api/store/multi-agent-specs`, `GET /api/store/multi-agent-specs/{name}`
and `POST /api/store/multi-agent-specs` — are in `store/MultiAgentSpecController.java`: the listing answers
name, agent count and saved time, the load answers the specification with the same validation warnings a
single specification carries, and the POST saves an edited specification back **at the version its manifest declares**
— editing and re-saving a loaded specification updates that version's row rather than adding one — gated by
the same `SpecValidation` (an invalid specification is refused).

Validation runs at the store's doors, through `store/SpecValidation.java`, which maps the spec-format
module's own validators — `AgentSpecValidator` over a single spec, `MultiAgentSpecValidator` plus each
member's own findings over a multi-agent specification. The gate is **errors-only**: the model-form checks emit
errors alone — the advisories live in the directory-form checks of `AgentSpecValidator`, which the
doors never call (`SpecValidation.java:21-22`). **Load warns, it does not refuse:** the load routes answer
with the specification plus a `warnings` list of every finding, the canvas draws the specification either way, and the
shell turns the list into a notification when the specification opens ([[studio-workspace-shell]]). **Import
refuses:** both import routes run the same validation before storing and refuse a specification that does not
validate clean — the path route returns the findings as its error, the upload route fails that entry
without aborting the folder — so an invalid specification never becomes a stored row. **Save keeps the narrower
rule:** `StoreController.java:97` refuses only an unreachable goal output via
`FlowValidator.goalOutputIssue`, the rule the Compose canvas enforces while you draw
([[studio-compose-editor]]).

Saved specifications live in the database; the filesystem is only an exchange format. Download and import
surface clear errors (unknown specification; not a valid agent-spec directory) and store nothing on failure.
The Process workspace ([[studio-process-workspace]]) exposes a per-spec **Download** button and an
**import** field (a filesystem path), and the shell's header carries the same four file actions for the
specification on screen.

## Pluggable trace backends

The `TraceStore` SPI (`append` / `read`) and its `TraceRecord` live in the `trace` module
(`modules/trace/`), not in the runtime module; the implementations stayed there — `JsonlTraceStore` is
the default and the CLI `--trace-dir` is unchanged. The studio adds `JpaTraceStore` against a storage
binding (same or separate database). `StorageContext` exposes a **delegating** `TraceStore` that
forwards to the current backend, so the backend can switch **at runtime** — `jsonl` (default),
`postgres-same` (the specifications' database), or `postgres-separate` (an independent database) — without the
record shape changing.

## Development database and test profile

`docker/docker-compose-infra.yml` (repo-level, the only compose file the studio uses) brings up a
`postgres:16` with a named volume (`studio-pgdata`) and fixed dev credentials —
`embabel_smith`/`embabel_smith`, database `embabel_smith`, host port **5433** → container 5432, with
a `pg_isready` healthcheck. It is the endpoint the Settings panel's Storage group shows as its
placeholder (5433 so it coexists with a Postgres already on the conventional 5432), and the compose
file's header comment states the same three names as its `environment:` block.

A gitignored `application-local.yaml` at `modules/studio/src/main/resources/` supplies the
dev settings: it sets `embabel-smith.studio.storage.url` to that endpoint and turns on
`spring.docker.compose`, so a plain dev run auto-starts the container and binds to it. It is reached
via `spring.profiles.default: local` in `application.yml`, which applies **only when no profile is
set** — an explicit profile skips it, so a packaged run never spawns the container; the studio's own
dev run is the case this rule governs. `make run-a2a` boots the **served surface**
(`a2a`) instead, which serves
against a spec source, needs no database, and sets no profile — its `EMBABEL_SMITH_SOURCE` and
`EMBABEL_SMITH_TRUST_TIER` come from the environment ([[a2a-endpoint]]). Note that the
file is gitignored by a bare `application-local.yaml` pattern (it would be ignored anywhere), and a
stray copy still lands in `target/classes` on a build. What to put in it is now committed beside it as
`application-local.sample.yaml` — compose `enabled` and `required` pointing at
`./docker/docker-compose-infra.yml`, plus the 5433 URL and the two `embabel_smith` credentials — so a
fresh clone can `cp` it instead of writing the file from memory. The test-classpath `application.yml`
keeps docker-compose off and points `embabel-smith.studio.storage.url` at in-memory H2, so the
`@SpringBootTest` classes pass with no docker.

The module's own `src/main/resources/application.yml` carries three settings the store path leans on.
`spring.servlet.multipart` is raised to **100MB per file / 100MB per request**, because the import
toolbar uploads whole agent-spec folders — dozens of YAML files — and Boot's single-attachment defaults
run out first. `server.tomcat.max-part-count` is raised to **450**, because Tomcat 11 refuses a multipart
request past **50 parts** by default and a folder arrives as one part per file — the whole `agent-specs`
catalog is 94 parts and would be refused whole; the cap sits above the upload controller's own 400-file
guard so that guard, with a named reason, refuses an oversized folder. The connector's default bites as a
bare `413` whose exception Spring relabels "Maximum upload size exceeded" — a count limit wearing a size
exception's name, which `spring.servlet.multipart` cannot touch. And `embabel-smith.studio.skills-dir`
(`application.yml:54`, env `EMBABEL_SMITH_STUDIO_SKILLS_DIR`) has no
default anywhere, so an unset value means the studio publishes skills nowhere and `GET /api/skills` lists
nothing rather than failing ([[embabel-smith-studio-web]]).

## A web-server gotcha worth knowing

The transitive `embabel-agent-eval` jar ships `spring.main.web-application-type=none` (it is a
headless CLI tool). Because Spring Boot 4 re-binds `spring.main.*` from the environment, that file
can shadow the module's `application.yml`, and the app would silently boot with **no HTTP server**.
`main()` therefore sets `spring.main.web-application-type=SERVLET` as a **system property** (higher
precedence than any classpath config file) — immune to the jar shadowing.

**Tests:** `StorageContextTest` (bind → write → rebind; the new binding serves, the old database is
untouched, the old pool is closed; unbound reports "storage not configured"; an unreachable endpoint
keeps the previous binding on a rebind, and binds the file-backed H2 fallback at startup),
`StorageSettingsControllerTest` (the storage-status and migrate routes),
`SpecsKeyMigrationTest` (H2: a name-keyed table is rebuilt on `(name,
version)` with its rows kept, an already-migrated table is left alone, and the re-key still works when
the store keeps identifiers lower-cased), `ProcessStoreTest` (save/list/load/discovery against a bound
H2), the `TraceControllerTest` (per-spec window over the store), and the endpoint-gated
`RestIntegrationIT` + `LiveLoopIntegrationIT` (full app boots and serves with the H2 test profile).
The re-key has a live counterpart, `SpecsKeyMigrationPostgresIT`, because the statements whose
spelling only Postgres decides are the DDL ones: it is `@Tag("live")` **and** gated on
`EMBABEL_SMITH_POSTGRES_URL`, and refuses any database whose name does not read as scratch
(`verify|test|scratch|tmp`) — a migration test that seeds by dropping a table must not be able to aim
at real data. The fallback banner and the migrate form are pinned by the shell's
`shell.boot.splash.test.ts` and `shell.storage.settings.component.test.ts`
([[studio-workspace-shell]]).
