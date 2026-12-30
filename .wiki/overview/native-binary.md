---
title: "The native embabel-smith binary"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "Makefile"
  - "pom.xml"
  - "modules/builder/builder-cli/pom.xml"
  - "scripts/native.sh"
  - "scripts/native-hints.sh"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/SpecFolders.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/BuilderAgentSpecPaths.java"
  - ".github/workflows/binary.yml"
  - "modules/builder/builder-cli/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/builder-native-hints/reachability-metadata.json"
  - "modules/builder/builder-cli/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/builder-traced-hints/reachability-metadata.json"
  - "modules/runtime/runtime-a2a/pom.xml"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptEngineConfig.java"
  - "modules/runtime/runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-native-hints/reachability-metadata.json"
  - "modules/runtime/runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-traced-hints/reachability-metadata.json"
  - "modules/runtime/runtime-a2ui/pom.xml"
  - "modules/runtime/runtime-a2ui/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-a2ui-hints/reachability-metadata.json"
  - "modules/studio/pom.xml"
  - "modules/studio/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/studio-native-hints/reachability-metadata.json"
  - "modules/studio/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/studio-traced-hints/reachability-metadata.json"
  - "docs/architecture/builder.md"
  - "docs/evidence/backlog.md"
updated_at: "2026-12-25"
---

# The native `embabel-smith` binary

`make native` compiles the builder CLI into one executable file, `modules/builder/builder-cli/target/embabel-smith`,
that starts without a JVM and needs no runtime on the machine (`docs/architecture/builder.md` §Native binary binary
is the run book). Same CLI, same flags — only how it starts changes. This is unrelated to GraalJS, which runs a
skill's JavaScript inside a live agent ([[skill-scripts-graaljs]]); same vendor, different mechanism.

## The `native` profile is opt-in per module

The root profile is `pluginManagement` only: it turns on GraalVM's reachability-hint metadata repository
and adds `--no-fallback`, `-H:+ReportExceptionStackTraces` and an `--exclude-config` that drops the stub
jline metadata the kotlin-compiler jar ships (`pom.xml:141-172`), and pins
`native-maven-plugin` to **0.11.5** because the 1.1.x line writes a hint schema the JDK-25 image tooling
cannot read (`pom.xml:55-58`). A module gets a binary only once it declares the plugins itself. The
builder was the first to, and the served surface now does too: `modules/runtime/runtime-a2a`'s
`native` profile carries the same three executions, with `native-maven-plugin` configured
`imageName` `embabel-smith-runtime-a2a` and `mainClass org.iromu.embabel.smith.a2a.EmbabelSmithA2aApplication`, so
building that module under `-Pnative` yields
`modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a`. There is no executable jar beside
it — the module is a library and a compiled image, and the engine module it runs,
`modules/runtime/runtime-common`, ships a plain jar with no `repackage` and no profile at all; the studio
compiles against that plain jar. A third module declares the
opt-in the same way — `modules/runtime/runtime-a2ui`, the browser surface over the engine
([[a2ui-surface]]): its `native` profile runs the same three executions with `imageName`
`embabel-smith-runtime-a2ui` and `mainClass org.iromu.embabel.smith.a2ui.A2uiSurfaceApplication`, and the module
pom names what it does **not** re-declare — the coding addon stays out of this image, `provided` and
`test` scopes both stopping at the modules that declare them and a2ui depending on neither, so the
binary resolves no coding tool groups just as its JVM boot does, and
the runtime jar's own native-image metadata travels with it, so the module adds a reflection entry
only for a gap its own build reports (below). The studio declares it too —
its pom runs the same three executions with `imageName` `embabel-smith-studio`
and `mainClass org.iromu.embabel.smith.studio.EmbabelSmithStudioApplication` — but no make target or
`binary.yml` leg builds that image; the Containers workflow does ([[containers]]). `make native` stays the builder's; the served surface's, studio's and
A2UI surface's images each come from a `-Pnative` invocation of their own. On the builder side the declared executions
are: `spring-boot:process-aot`, then a
`maven-resources-plugin` `fold-aot-output` execution at `prepare-package` that copies
`target/spring-aot/main/{classes,resources}` into `target/classes` — the one directory `native-image`
already has on its classpath. The pom comment records why the fold exists rather than a direct output
path: pointing `process-aot` at `target/classes` **deletes the module's compiled classes**. A second
`prepare-package` execution, `specification-specs-beside-binary`, is described below. Then
`native-image` runs `compile-no-fork` at `package` with `imageName` `embabel-smith`.

`make native` is `package -Pnative -DskipTests -pl :builder-cli -am` (`Makefile:127-128`);
`scripts/native.sh` is that same call behind an sdkman selection that prefers the **25.6.5.1** patch the CI
workflow pins (`GRAAL_VERSION` overrides it) and falls back to the rolling `25-graalce` with a printed
warning when that candidate is not installed locally — asking sdkman for a version it does not have would
hang the script on a network call. A local build can therefore run on a GraalVM other than the one CI
proves, and the script prints the expected patch beside `native-image --version` so the mismatch is on
the screen. Skipping the
tests is deliberate — `process-aot` rewrites the module's classes and the suite is not native-aware.

## Two hint directories, one of them generated

Static analysis cannot see everything the CLI reaches, so the builder's
`src/main/resources/META-INF/native-image/` carries two directories. `builder-native-hints/` is hand-written and 76 lines: the Kotlin-reflected
`LlmDataBindingProperties`, globs for the provider model catalogs (`models/**/*.yml`), the bundled
prompts (`prompts/*.jinja`) and the builder's own specifications (`specs/*/*.yml`, `specs/**/*.yml`) that Embabel
opens by name, and several entries the file's own comment keeps for
gaps the tracing agent cannot rediscover — `ToolGroupMetadata$Companion`, whose factory `ValidationToolGroup`
locates by scanning `getMethods()` for a signature whose JVM name contains a hyphen, so a trace comes back
empty without it; and `BuildCommand$FlowConverter` together with the `BuildCommand.flow` *field*, because
picocli reads every `@Option` field's initial value when it clears a subcommand's scope, which means an
unregistered `flow` fails every `embabel-smith build` rather than only the ones that name a flow — and the
argument-free native smoke cannot see either half. The same two rules now apply three times more, all of
them found by running an image rather than by guessing (§The skill path): `skills.spec.SkillDefinition`
with `SkillMetadata`, which is what lets an image load a published skill folder instead of dying in
kotlin-reflect; `skills.Skills` itself, because `Skills.tools()` hands the reference to
`MethodToolFactory.fromInstance`, which enumerates its declared members over `KClass.memberScope`; and
`SkillRunCommand.skillDir` with `.request` — `addSubcommand` is a compile-time call, so an image missing
those two fields still registers `embabel-smith skill-run` and then rejects its own arguments with
`Unknown options: --skill-dir` and a usage line of `Usage: embabel-smith skill-run` with nothing after it, which
reads as a mistyped flag rather than as the missing registration it is. `builder-traced-hints/` is **generated and
committed** — 26 717 lines, 1 680 reflection entries and 3 568 resource globs — produced by
`scripts/native-hints.sh`, which runs four CLI invocations and then the whole offline Surefire suite
under the tracing agent. The suite is what leaks: of the file's 1 680 reflection entries, 157 name a
`*Test` type, 141 of those carry a method list, and 634 name test methods verbatim
(`DualCandidateBuildTest.aCycleTheReorderSettlesIsRepairedStoredAndPublished`). The file was fully
regenerated for the Embabel 1.5.6 classpath (`812ab7d0`): the bump added thinking entries to the
Anthropic model catalog, the loader binds `ThinkingConfiguration` through kotlin-reflect's
default-argument call, and an image built without that registration died on the first context refresh
with `MissingReflectionRegistrationError` — so the tracer was re-run on the pinned 25.6.5.1 JDK and the
result copied in per the script's contract, the hand-written file untouched. The 53 types the old file
carried that the new trace did not reach are old-path artifacts — test class names and pre-bump class
names; the trace recipe's default model is the OpenAI-line endpoint, so the anthropic
client-invocation path stays unmeasured, as it was before.
Both directories are load-bearing — drop the hand-written one and the catalogs and prompts stop resolving,
drop the traced one and the third-party, Jinjava and provider-SDK reflection goes with it. The pair grows
"by failure rather than by guesswork": a `MissingReflectionRegistrationError` names the entry to add. The
script also wants a dependency classpath dump at `/tmp/embabel-smith-cp.txt` (`CP_FILE` overrides) that nothing in
the repo writes — `examples/embabel-smith-cli.sh:38` caches its own dump under a different name (its install
step's stdout goes to `/dev/null`, because the caller captures the function's stdout as the classpath and
the forked test JVMs' Spring logs riding into it kill the CLI on the first project class it resolves,
dbeb3751).

Those two are the builder's. Repo-wide there are seven hint directories, because the engine module
declares the pair the served surface's image inherits under
`modules/runtime/runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/`:
`runtime-native-hints/`, 652 hand-written lines, and `runtime-traced-hints/`, 13 980 generated ones. The
hand-written file carries the same method — an entry per gap the image itself reported — and much of it is
carried over from the builder on a control measurement rather than a local one, because the two binaries
run the identical Embabel: the provider-catalogue globs (unregistered, the binary logs an empty model list
and the context dies before picocli ever runs, so `--help` exits 1 with a stack trace and every other check
is poisoned), `LlmDataBindingProperties`, the `api.annotation` types the platform's structure validators
read as class literals — unregistered those segfault inside the annotation parser rather than printing a
`MissingReflectionRegistrationError`, so there was no advice to follow — and, distinctive to this binary,
`PromptInjectionGuardRail`: `application.yml` names it by string and the registry instantiates it
reflectively once per boot, a call site no static analysis can see. Deleting the guardrail line from that
file would ship a runtime with no input guardrail and call it a configuration choice, so the entry is the
honest fix. The iteration-8 wave grew the file by 109 lines: Tomcat, Jasper, commons-logging,
HttpClient 5 and log4j/slf4j entries — the servlet host's own infrastructure, which the builder's binary
never carried.

The fifth is not a pair but one entry: `runtime-a2ui-hints/reachability-metadata.json`, a single
reflection registration for the `Presentation` record. Its own comment names the gap the module's
binary boot proved — the catalog's declaring specification (`agent-specs/topic-brief`) is the only specification
carrying an `a2ui.yml`, and without the record's constructor registered the image fails to parse
exactly that specification: the validator answers `PARSE_ERROR`, the folder source drops the specification with a
warning no surface endpoint shows, and the binary serves the catalog minus one goal. It is the one
gap because the runtime jar's hints register every other spec-format model record and travel with
this module's binary — the engine module ships no binary of its own; the served A2A surface is
the `runtime-a2a` module's image and the browser endpoints live in the runtime-a2ui module ([[a2ui-surface]]). The sixth and seventh are the
studio's pair — `studio-native-hints/`, 17 hand-written lines, and `studio-traced-hints/`, 18 673
generated ones. No make target or `binary.yml` leg compiles that image, but the Containers workflow
does ([[containers]]): `docker/Dockerfile`'s build stage compiles all three images from one reactor call
and its probe boots the studio binary with `SPRING_PROFILES_ACTIVE=container`, requiring `/api/status`
to answer and the served `index.html` to name an asset the image can serve. What no check does is
regenerate the traced half or verify it against a live model.

One path is untraced by construction: none of the four invocations passes `--flow specification`
(`scripts/native-hints.sh:33-37`), and the one test that really deploys a specification is `@Tag("live")`, so the
offline Surefire run skips it too ([[embabel-smith-builder]]). That is why the specification's *resource* half is written
by hand rather than waited for: `builder-native-hints` registers `specs/*/*.yml` and `specs/**/*.yml`, and
the `native` profile's `specification-specs-beside-binary` execution copies
`modules/builder/builder-common/src/main/resources/specs` to `target/specs`, next to the binary. Both halves
are needed and neither alone is enough. Registering the globs puts the 48 specification files *in* the image, which
makes an individual file resolve by name; it does not make a specification's directory listable, because an image
carries resources as a flat named set with no directory entries. `spec-format`'s `io/SpecFolders.java`
closes that half: the classpath route answers first — so an override left set in someone's shell cannot
shadow the specification that compiled in — and only when it cannot list does the call fall through, in order, to
`embabel-smith.specs.dir` / `EMBABEL_SMITH_SPECS_DIR` and then to a `specs/` folder beside the running program's own
executable, which is what the beside-binary copy exists for. That third route is inert on a JVM, where the
running program is `java`. The location is named by `builder/core/BuilderAgentSpecPaths.java#ROOT` (`specs`).
What the fallback refuses is a silent swap: a fallback answering after the class loader *located* the
resource logs a warning naming both copies, and a total miss names every route it tried rather than
guessing file names. None of it is proven on an image — nothing on record drives a specification flow from
`./target/embabel-smith`, so whether a GraalVM image reports its own executable path (the third route needs it,
the second does not) and whether the two globs carry all 48 files both stay open. The specification flow's
*reflection* needs therefore still enter the file only when a binary first trips over them.

## CI builds it, on demand

`.github/workflows/binary.yml` is manual-only: its one trigger is `workflow_dispatch` (`:5-7` — "Manual-only
while the fixes are debugged; the PR trigger and its path filters return when the iteration is ready"), so
nothing builds the binary automatically today. It downloads **GraalVM 25.6.5.1** from
`graalvm-ce-builds` rather than a setup action, asserting `JAVA_HOME` is the unpack root because
`bin/native-image` is a symlink into `lib/svm`; adds 6 G of swap and caps the compiler with
`-J-Xmx14g`; then runs `make native` under a 75-minute timeout. Before invoking anything it asserts a
`specs/` folder sits beside the binary, failing with a note about the missing `target/specs` when there is
none — the no-argument smoke cannot notice that absence, and a binary without the folder refuses on its
first specification flow. The smoke runs the binary with no
arguments and requires a `Usage: embabel-smith` banner and exit code ≤ 2 (picocli exits 2 by design; 1/137/139
would mean a crash). The artifact is two paths — `modules/builder/builder-cli/target/embabel-smith` and
`modules/builder/builder-cli/target/specs` — uploaded with their common ancestor stripped so an unpacked
download has the folder beside the binary, and kept 7 days. Upload is builder-only — the
surface image is built and booted in its own step and never archived.

That step is why a green run is no longer a builder-only claim. The workflow packages
`:runtime-a2a -am` under the same GraalVM, boots
`modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a` on a free port, and
probes four things: `GET /api/v1/platform-info` (the readiness gate — if the compiled binary never bound
a port, the build did not decide to serve, and no later env var reopens that choice), the agent card at
`/a2a/.well-known/agent.json` including a `skills` list, the admin listing `GET /api/admin/runs`
answering 200 with a JSON array (`.github/workflows/binary.yml:184`) — the admin client rides with the
enabled host, and its controller and record types answer only if the image's reachability metadata
carries them — and a real `POST /a2a` `message/send` whose goal
comes from the card. The POST is the point of the leg: a `GET` never touches inbound Jackson record
construction, and a missing accessor answers 500 there and nowhere else. The tier blocks before a model,
so this leg needs no endpoint or key. What a green run still does **not** cover is any live model call,
any non-Linux platform, or the test suite — these two smokes are all the check is. See [[build-tooling]] for what the other workflow verifies. `binary.yml` builds and boots the
runtime-a2a image and nothing else: the runtime-a2ui module's opt-in is declared but the binary workflow
never builds `embabel-smith-runtime-a2ui`, and the Containers workflow's a2ui leg ([[containers]]) boots
it on `/api/status` and its renderer bundle rather than on the catalog completeness the `Presentation`
entry was proved by — the file's comment says the gap came from a boot that served the catalog minus one
goal, and no check has repeated that specific proof since.

## The skill path, measured on both binaries

`docs/evidence/backlog.md` §Builder — skill scripts, the bullet that opens "The switch-ON native image cannot load
a skill folder", runs one `--target skill` command line through two images built from the same
tree. The image whose build baked the switch in dies uncaught in `main` at the eval stage:
`kotlin.reflect.jvm.internal.KotlinReflectionInternalError: Unresolved class: class
com.embabel.agent.skills.spec.SkillDefinition`, through `EvalRunner.run → SkillScriptHost.skillsFor →
Skills.withLocalSkills → DefaultDirectorySkillDefinitionLoader.load` into Jackson's Kotlin introspection.
The control — the image built with no `SPRING_APPLICATION_JSON` — completes that same command
line and prints a verdict (`SKILL BUILD BLOCKED at eval …`, `skill lift: +0.000`), with **0** occurrences
of that error. So no page may say the native binary cannot reach the skill path: it reaches it and
finishes it. What the switch-ON image cannot carry is the engine bean, and the same build on a
plain JVM with the same switch does reach the tool loop — which is what makes the gap the image's
reflection metadata rather than the wiring.

That silence was the gap, and the hand-written half of it is now closed:
`builder-native-hints/reachability-metadata.json` names `skills.spec.SkillDefinition`, `SkillMetadata` and
`skills.Skills`.
The committed traced file's silence over those packages is now history: the trace the previous file came
from (`ab28a90`, 2026-11-23 03:46) predated the bump wave and never saw a call site to record — `2b16c27`
(13:08 the same day) is the commit that made the path reachable (the same bullet of
`docs/evidence/backlog.md` §Builder — skill scripts, and the same reasoning at
`docs/architecture/builder.md`) — and the regenerated file (`812ab7d0`, §Two hint directories) carries
the `com.embabel.agent.skills.*` registrations itself. An entry being present is not
the same claim as an entry working, so the claim here is a run: `target/embabel-smith skill-run --skill-dir
<published-folder> <request>` on an image built from this tree prints `skills loaded: <name>`, answers the
request, exits **0**, and logs **0** occurrences of `Unresolved class`. Two of the three entries were only
findable that way. With `skills.spec` registered and nothing else, the image loads the folder and prints
that line, then dies one frame later at `Unresolved class: class com.embabel.agent.skills.Skills` —
`PromptRunner.withReference` calls `Skills.tools()`, which hands the reference to
`MethodToolFactory.fromInstance`, and that enumerates the reference's declared members over
`KClass.memberScope`. And with neither option field registered, the image registers `embabel-smith skill-run` and
rejects its own arguments, because `addSubcommand` is a compile-time call while picocli's view of a
command's shape is reflective. Neither gap was reachable from a trace or from the switch-OFF control build:
with the engine off nothing in `modules/` constructs a `Skills` for `tools()` to run on, so this route is the
first thing that ever asked. Two qualifiers on what that proves: the toolchain was `25-graalce`
(GraalVM CE 25+37) rather than the `25.0.2` the workflow pinned then, and the run carries no engine — its own
loader logs `Skill '…' contains scripts, but script execution is not yet supported`, which is the AOT rule
below behaving as documented rather than a fresh gap. A script tool *callable* inside an image still needs
one built with the switch baked in, and stays unmeasured.

Why no runtime switch rescues an image built without the property is an AOT rule rather than a boot-time
one: `process-aot` evaluates the engine's `@ConditionalOnProperty`, so an image built without the property
in the Maven environment cannot have the bean added afterwards by any runtime switch — `MAVEN_OPTS=-D…`
does not reach `process-aot`, while `SPRING_APPLICATION_JSON` in the build environment does
(`docs/evidence/backlog.md` §Builder — skill scripts, same bullet). A boot started with the property set therefore proves nothing about which
beans the image holds; the build already decided that. Nor does a green boot prove anything about script
execution in either direction, because the engine builds its Truffle `Context` lazily inside `execute` —
nothing runs at startup that could fail (`docs/evidence/backlog.md` §Builder — skill scripts, same bullet).

What a green native run proves is therefore still only what the section above says it proves. Script
execution *inside* an image has never been observed on either binary: the switch-baked one died before the
tool loop and the control never had an engine to run. The served surface's image is a third shape and adds
no measurement either: its engine choice is a boot-time read rather than a build-time decision —
`ScriptEngineConfig` avoids `@ConditionalOnProperty` on exactly this AOT ground — so the builder's
baked-gate problem does not arise there, and the engine is one of six values
`embabel-smith.tools.scripts.engine` accepts (`ScriptEngineConfig.java:66`) — `none`, `process`,
`docker`, `podman`, `graaljs` or `graalpy`, the wave's graalpy included, which a native binary refuses
(`ScriptEngineConfig.java:213`). No image boot has run a script on any value.
The task list that tracked that open item went
with the planning trees, so what survives at HEAD is the finding itself in `docs/evidence/backlog.md` §Builder
— skill scripts, which records that the registration landed, plus the boxes
[`docs/evidence/backlog.md`](../../docs/evidence/backlog.md) §Pending right now still carries. Two of the
four bear on this page: `builder-as-agent-harness` 1.5, a verification chore that `make native` builds and
the binary boots with the script engine on the classpath, and `builder-skill-script-host` 4.2, a
wiki-and-Pages chore. What settles
the question is therefore still a run rather than a checkbox: a booted image loading a folder, not a
successful build. The native half is a hint with a reason attached, not a
redistribution of what the binary can do.
