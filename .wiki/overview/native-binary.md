---
title: "The native embabel-smith binary"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "Makefile"
  - "pom.xml"
  - "modules/builder/embabel-smith-builder/pom.xml"
  - "scripts/native.sh"
  - "scripts/native-hints.sh"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/io/SpecFolders.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/core/BuilderPackPaths.java"
  - ".github/workflows/binary.yml"
  - "modules/builder/embabel-smith-builder/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/builder-native-hints/reachability-metadata.json"
  - "modules/builder/embabel-smith-builder/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/builder-traced-hints/reachability-metadata.json"
  - "modules/runtime/embabel-smith-runtime-a2a/pom.xml"
  - "modules/runtime/embabel-smith-runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-native-hints/reachability-metadata.json"
  - "modules/runtime/embabel-smith-runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-traced-hints/reachability-metadata.json"
  - "modules/runtime/embabel-smith-runtime-a2ui/pom.xml"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/runtime-a2ui-hints/reachability-metadata.json"
  - "modules/embabel-smith-studio/pom.xml"
  - "modules/embabel-smith-studio/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/studio-native-hints/reachability-metadata.json"
  - "modules/embabel-smith-studio/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/studio-traced-hints/reachability-metadata.json"
  - "docs/architecture/builder.md"
  - "docs/evidence/backlog.md"
updated_at: "2026-12-10"
---

# The native `embabel-smith` binary

`make native` compiles the builder CLI into one executable file, `modules/builder/embabel-smith-builder/target/embabel-smith`,
that starts without a JVM and needs no runtime on the machine (`docs/architecture/builder.md` §Native binary binary
is the run book). Same CLI, same flags — only how it starts changes. This is unrelated to GraalJS, which runs a
skill's JavaScript inside a live agent ([[skill-scripts-graaljs]]); same vendor, different mechanism.

## The `native` profile is opt-in per module

The root profile is `pluginManagement` only: it turns on GraalVM's reachability-hint metadata repository
and adds `--no-fallback` and `-H:+ReportExceptionStackTraces` (`pom.xml:137-160`), and pins
`native-maven-plugin` to **0.11.5** because the 1.1.x line writes a hint schema the JDK-25 image tooling
cannot read (`pom.xml:50-53`). A module gets a binary only once it declares the plugins itself. The
builder was the first to, and the served surface now does too: `modules/runtime/embabel-smith-runtime-a2a`'s
`native` profile carries the same three executions, with `native-maven-plugin` configured
`imageName` `embabel-smith-runtime-a2a` and `mainClass org.iromu.embabel.smith.a2a.EmbabelSmithA2aApplication`, so
building that module under `-Pnative` yields
`modules/runtime/embabel-smith-runtime-a2a/target/embabel-smith-runtime-a2a`. There is no executable jar beside
it — the module is a library and a compiled image, and the engine module it runs,
`modules/runtime/embabel-smith-runtime-common`, ships a plain jar with no `repackage` and no profile at all; the studio
compiles against that plain jar. A third module declares the
opt-in the same way — `modules/runtime/embabel-smith-runtime-a2ui`, the browser surface over the engine
([[a2ui-surface]]): its `native` profile runs the same three executions with `imageName`
`embabel-smith-runtime-a2ui` and `mainClass org.iromu.embabel.smith.a2ui.A2uiSurfaceApplication`, and the module
pom names what it does **not** re-declare — the coding addon stays out of this image, `provided` and
`test` scopes both stopping at the modules that declare them and a2ui depending on neither, so the
binary resolves no coding tool groups just as its JVM boot does, and
the runtime jar's own native-image metadata travels with it, so the module adds a reflection entry
only for a gap its own build reports (below). The studio declares it too —
its pom runs the same three executions with `imageName` `embabel-smith-studio`
and `mainClass org.iromu.embabel.smith.studio.EmbabelSmithStudioApplication` — but no CI leg or make target builds
that image. `make native` stays the builder's; the served surface's, studio's and
A2UI surface's images each come from a `-Pnative` invocation of their own. On the builder side the declared executions
are: `spring-boot:process-aot`, then a
`maven-resources-plugin` `fold-aot-output` execution at `prepare-package` that copies
`target/spring-aot/main/{classes,resources}` into `target/classes` — the one directory `native-image`
already has on its classpath. The pom comment records why the fold exists rather than a direct output
path: pointing `process-aot` at `target/classes` **deletes the module's compiled classes**. A second
`prepare-package` execution, `pack-specs-beside-binary`, is described below. Then
`native-image` runs `compile-no-fork` at `package` with `imageName` `embabel-smith`.

`make native` is `package -Pnative -DskipTests -pl :embabel-smith-builder -am` (`Makefile:125-126`);
`scripts/native.sh` is that same call behind an sdkman selection that prefers the **25.0.2** patch the CI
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
prompts (`prompts/*.jinja`) and the builder's own packs (`specs/*/*.yml`, `specs/**/*.yml`) that Embabel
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
committed** — 12 754 lines, 1 413 reflection entries and 490 resource globs — produced by
`scripts/native-hints.sh`, which runs four CLI invocations and then the whole offline Surefire suite
under the tracing agent. The suite is what leaks: of the file's 1 413 reflection entries, 92 name a
`*Test` type, 88 of those carry a method list, and 47 name test methods verbatim
(`DualCandidateBuildTest.aCycleTheReorderSettlesIsRepairedStoredAndPublished`). The agents-pack rename
edited this file **in place** rather than re-running the tracer — six class names across 7 rewritten
lines, 5 `type` entries and 2 resource globs, none added or removed — so every other entry still dates
from the 2026-11-23 trace below.
Both directories are load-bearing — drop the hand-written one and the catalogs and prompts stop resolving,
drop the traced one and the third-party, Jinjava and provider-SDK reflection goes with it. The pair grows
"by failure rather than by guesswork": a `MissingReflectionRegistrationError` names the entry to add. The
script also wants a dependency classpath dump at `/tmp/embabel-smith-cp.txt` (`CP_FILE` overrides) that nothing in
the repo writes — `examples/embabel-smith-cli.sh:53` caches its own dump under a different name.

Those two are the builder's. Repo-wide there are seven hint directories, because the engine module
declares the pair the served surface's image inherits under
`modules/runtime/embabel-smith-runtime-common/src/main/resources/META-INF/native-image/org.iromu.embabel.smith/`:
`runtime-native-hints/`, 543 hand-written lines, and `runtime-traced-hints/`, 13 980 generated ones. The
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
honest fix.

The fifth is not a pair but one entry: `runtime-a2ui-hints/reachability-metadata.json`, a single
reflection registration for the `Presentation` record. Its own comment names the gap the module's
binary boot proved — the catalog's declaring pack (`agent-specs/topic-brief`) is the only pack
carrying an `a2ui.yml`, and without the record's constructor registered the image fails to parse
exactly that pack: the validator answers `PARSE_ERROR`, the folder source drops the pack with a
warning no surface endpoint shows, and the binary serves the catalog minus one goal. It is the one
gap because the runtime jar's hints register every other embabel-smith-common model record and travel with
this module's binary — the engine module ships no binary of its own; the served A2A surface is
runtime-a2a's image and the browser endpoints live in the a2ui module ([[a2ui-surface]]). The module's pom carries one more native-adjacent pin: a
direct `org.graalvm.polyglot` pair at **25.0.2** that holds the classpath to the Truffle line of the
distribution building the image, against the root's dependency management at 25.4.4.1.1 — the same
mismatch that kills `native-image` at startup with a `NoSuchMethodError` in `SubstrateTruffleRuntime`,
named in the runtime's and the builder's poms for the same reason. The sixth and seventh are the
studio's pair — `studio-native-hints/`, 17 hand-written lines, and `studio-traced-hints/`, 18 673
generated ones — the one pair no check compiles: `make native` stays the builder's, the native-image
workflow's other leg builds the runtime, and nothing builds `embabel-smith-studio` at all, so the repo holds
no evidence about that image's boot.

One path is untraced by construction: none of the four invocations passes `--flow pack`
(`scripts/native-hints.sh:42-51`), and the one test that really deploys a pack is `@Tag("live")`, so the
offline Surefire run skips it too ([[embabel-smith-builder]]). That is why the pack's *resource* half is written
by hand rather than waited for: `builder-native-hints` registers `specs/*/*.yml` and `specs/**/*.yml`, and
the `native` profile's `pack-specs-beside-binary` execution copies
`modules/builder/embabel-smith-builder/src/main/resources/specs` to `target/specs`, next to the binary. Both halves
are needed and neither alone is enough. Registering the globs puts the 48 pack files *in* the image, which
makes an individual file resolve by name; it does not make a pack's directory listable, because an image
carries resources as a flat named set with no directory entries. `embabel-smith-common`'s `io/SpecFolders.java`
closes that half: the classpath route answers first — so an override left set in someone's shell cannot
shadow the pack that compiled in — and only when it cannot list does the call fall through, in order, to
`embabel-smith.specs.dir` / `EMBABEL_SMITH_SPECS_DIR` and then to a `specs/` folder beside the running program's own
executable, which is what the beside-binary copy exists for. That third route is inert on a JVM, where the
running program is `java`. The location is named by `builder/core/BuilderPackPaths.java#ROOT` (`specs`).
What the fallback refuses is a silent swap: a fallback answering after the class loader *located* the
resource logs a warning naming both copies, and a total miss names every route it tried rather than
guessing file names. None of it is proven on an image — nothing on record drives a pack flow from
`./target/embabel-smith`, so whether a GraalVM image reports its own executable path (the third route needs it,
the second does not) and whether the two globs carry all 48 files both stay open. The pack flow's
*reflection* needs therefore still enter the file only when a binary first trips over them.

## CI builds it, on demand

`.github/workflows/binary.yml` is manual-only: its one trigger is `workflow_dispatch` (`:5-6` — "Manual-only
while the fixes are debugged; the PR trigger and its path filters return when the iteration is ready"), so
nothing builds the binary automatically today. It downloads **GraalVM 25.0.2** from
`graalvm-ce-builds` rather than a setup action, asserting `JAVA_HOME` is the unpack root because
`bin/native-image` is a symlink into `lib/svm`; adds 6 G of swap and caps the compiler with
`-J-Xmx14g`; then runs `make native` under a 75-minute timeout. Before invoking anything it asserts a
`specs/` folder sits beside the binary, failing with a note about the missing `target/specs` when there is
none — the no-argument smoke cannot notice that absence, and a binary without the folder refuses on its
first pack flow. The smoke runs the binary with no
arguments and requires a `Usage: embabel-smith` banner and exit code ≤ 2 (picocli exits 2 by design; 1/137/139
would mean a crash). The artifact is two paths — `modules/builder/embabel-smith-builder/target/embabel-smith` and
`modules/builder/embabel-smith-builder/target/specs` — uploaded with their common ancestor stripped so an unpacked
download has the folder beside the binary, and kept 7 days. Upload is builder-only — the
surface image is built and booted in its own step and never archived.

That step is why a green run is no longer a builder-only claim. The workflow packages
`:embabel-smith-runtime-a2a -am` under the same GraalVM, boots
`modules/runtime/embabel-smith-runtime-a2a/target/embabel-smith-runtime-a2a` on a free port, and
probes three things: `GET /api/v1/platform-info` (the readiness gate — if the compiled binary never bound
a port, the build did not decide to serve, and no later env var reopens that choice), the agent card at
`/a2a/.well-known/agent.json` including a `skills` list, and a real `POST /a2a` `message/send` whose goal
comes from the card. The POST is the point of the leg: a `GET` never touches inbound Jackson record
construction, and a missing accessor answers 500 there and nowhere else. The tier blocks before a model,
so this leg needs no endpoint or key. What a green run still does **not** cover is any live model call,
any non-Linux platform, or the test suite — these two smokes are all the check is. See [[build-tooling]] for what the other workflow verifies. CI builds and boots the served surface's
image, and nothing else: the a2ui module's opt-in is declared but no workflow or make target builds
`embabel-smith-runtime-a2ui` yet, so what proved the `Presentation` reflection entry was a boot of that
module's own image rather than a green CI run — the file's comment says the gap came from the boot,
and no archived check has repeated it since.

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
The committed traced file still greps no hit for `com.embabel.agent.skills.*`, and that silence is not
evidence that nothing was missing: the traced hints came from `ab28a90` (2026-11-23 03:46), and `2b16c27`
(13:08 the same day) is the commit that made the path reachable, so the tracer never saw a call site to
record (the same bullet of `docs/evidence/backlog.md` §Builder — skill scripts, and the same
reasoning at `docs/architecture/builder.md`). An entry being present is not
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
(GraalVM CE 25+37) rather than the `25.0.2` the workflow pins, and the run carries no engine — its own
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
baked-gate problem does not arise there, and `graaljs`
is one of the five values a boot of that image can select. No image boot has run a script on any value.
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
