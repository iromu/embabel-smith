# Build a pack

Generate, validate, gate and publish an agent spec or an Agent Skill from a sentence or from documents.

Mechanism: [`../architecture/builder.md`](../architecture/builder.md) — pipeline, techniques, targets,
the `--flow` drivers, evaluation bounds.

## Prerequisites

- A model endpoint in the environment: `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`,
  `OPENAI_CUSTOM_MODELS`, `EMBABEL_MODELS_DEFAULT_LLM`.
- Input, one of: a description, a directory of `.md`/`.markdown`/`.txt` documents (`--docs`), or a
  blueprint directory. `--docs` reads those extensions only, never source code.
- An output source: `folder:<path>` or `git:<url>[@ref]`.

## The command

```
embabel-smith build ("<description>" | --docs <path>) --out <folder:…|git:…>
            [--extract] [--target agent-spec|skill]
            [--technique single-shot|embabel] [--flow java|pack|agentic|harness] [--max-refine <n>]
            [--min-lift <n>] [--max-inspect <n>] [--full-inspection] [--overwrite] [--push]

embabel-smith blueprint (--repo <git-url> | --zip <archive> | --path <dir>) --out <dir>
                [--subdir <directory-in-the-repo>] [--overwrite]
```

Name exactly one of `<description>` and `--docs`; naming neither or both is a usage error.

| Flag | Effect |
| --- | --- |
| `--target` | `agent-spec` (default) or `skill` |
| `--technique` | `single-shot` (default) or `embabel`, the NL compiler |
| `--flow` | who issues the generation call: `java` (default), `pack`, `agentic`, `harness` |
| `--max-refine` | refinement rounds, default 3 |
| `--max-inspect` | redrafts when the skill inspection gate refuses a draft (up to 2) |
| `--min-lift` | the skill target's gate on the with/without pass-rate lift |
| `--full-inspection` | request the checks that need an external scanner |
| `--extract` | run the discovery prompt over `--docs` first; costs a model call |
| `--overwrite` / `--push` | replace an existing destination / push a `git:` publish |

`--extract` over a blueprint is the wrong direction: a blueprint already *is* the discovery output, and
`embabel-smith blueprint` over a repository is the job that prompt was written for.

`embabel-smith blueprint` ends in documents, not a published capability: it writes the seven discovery
deliverables plus an index, which is exactly what `--docs` reads. Its one check is completeness — an
answer carrying four of seven writes those four, names the three it missed, and exits 1.

## Start the CLI

`mvn spring-boot:run -Dspring-boot.run.arguments="build --docs …"` does **not** work — the plugin passes
the whole string as one argv entry and picocli reports `Unmatched argument at index 0`. Use one of:

```bash
cd examples
./generate-blueprint.sh https://github.com/OmegaMc1331/agentic-software-factory.git
./generate-spec.sh Aurora                       # agent spec, single-shot
./generate-spec.sh Aurora --technique embabel   # the NL compiler; expected to block
./generate-skill.sh Aurora                      # skill, gated on the with/without lift

for b in Aurora Sentinel TradingAgents; do
  ./generate-spec.sh "$b" -- --max-refine 0   || true     # || true: a blocked build is data
done
```

Those scripts source `examples/embabel-smith-cli.sh`, which starts the CLI as a plain `java -cp` of the module's
classes plus a Maven-resolved classpath. `EMBABEL_SMITH_LLM_ENV` points it at a different endpoint env file;
`EMBABEL_SMITH_CP` supplies a pre-resolved classpath; `EMBABEL_SMITH_JAVA_OPTS` passes JVM arguments ahead of `-cp`,
which is the route for a builder switch with no CLI flag (`EMBABEL_SMITH_JAVA_OPTS=-Dembabel-smith.builder.skill-scripts.enabled=true`).

Or compile the binary and run it directly:

```bash
make native                                     # GraalVM JDK with native-image required
modules/builder/embabel-smith-builder/target/embabel-smith build --help
scripts/native.sh                               # same build, sdkman-selected GraalVM
```

## Check the output

A run leaves three things under `examples/out/<blueprint>/<cell>/`:

| File | Content |
| --- | --- |
| `report.md` | the CLI's report only — the candidate chosen, the eval score, the stage a blocked build stopped at, the issues |
| `build.log` | everything the JVM wrote, startup chatter and every timeout included |
| `published/` | the pack, when every gate passed |

The verdict line reads `BUILD OK: …` or `BUILD BLOCKED at <stage> (<name>)`. A `BUILD OK` is a
published-candidate assertion — the `published:` line follows it — so a recorded `built N of 3` is a
*published* N of 3. `examples/out/` is gitignored.

## Verify against a real model

Building against a live endpoint is a run you start by hand, not a test phase, because a full sweep of
the three blueprints across both targets costs on the order of a hundred model calls and fifty minutes.
Each script states its own cost in its header; `generate-skill.sh` is roughly fifteen times more
expensive per blueprint than it looks.

```bash
grep -rn '@Tag("live")' modules/*/src/test | grep -v '\*'   # the live tests make test-live runs
```

That list is the builder's `LiveBuildIntegrationIT`, `LiveExampleBuildIT`,
`eval/DeployedBuilderPackCallsValidatePackIT` and one method of `eval/ToolGroupBindingTest`, the
runtime's `LiveRunIntegrationIT`, `LiveRunEndedByABoundIT`, `core/LiveSkillReferenceIT` and
`a2a/EmbabelSmithA2aLiveIT`, the a2ui surface's `LiveTopicBriefSurfaceRunIT`, and the studio's
`improve/RestIntegrationIT`, `improve/LiveLoopIntegrationIT` and
`storage/PacksKeyMigrationPostgresIT`. The `examples/` scripts are not part of it.

## If … then …

- **`Unmatched argument at index 0`** — the CLI was started through `spring-boot:run` arguments. Use a
  script, `java -cp`, or the native binary.
- **`No model endpoint env file at …`** — point `EMBABEL_SMITH_LLM_ENV` at a file exporting
  `OPENAI_CUSTOM_BASE_URL` and `OPENAI_CUSTOM_API_KEY`.
- **`NO REPORT: the CLI printed no verdict line`** — the run never reached a gate. `report.md` carries
  the CLI's last twenty untimestamped lines; `build.log` has the rest.
- **`BUILD BLOCKED at publish`** — a same-named pack already exists in the destination. That is a
  collision refusal, not an IO failure.
- **`--technique embabel` blocks a multi-step pack** — a known upstream limit, not a fault in the
  candidate. See [`../architecture/builder.md`](../architecture/builder.md) §Upstream limit.
- **The native binary dies naming `BuildCommand.flow`** — a missing reflection entry, not a usage
  error. Invoke a real subcommand to prove a binary; `--help` on the root path never builds a
  subcommand's option model.
