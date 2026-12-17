# Quickstart

Get the repository built, green and running one loop end to end.

Mechanism: [`../architecture/modules.md`](../architecture/modules.md) — module map, the live-test gate,
ports, build entry points.

## Prerequisites

| Need | Where it comes from |
| --- | --- |
| JDK 25 | root `pom.xml` sets `<java.version>25</java.version>` |
| Maven | `./mvnw` at the root; the `Makefile` prefers it and falls back to a system `mvn` |
| Docker | only for the studio's development Postgres — [`operate-the-studio.md`](operate-the-studio.md) |
| A model endpoint | four env vars, below. Nothing is baked into any artifact |

Point the run at any OpenAI-compatible backend:

```bash
export OPENAI_CUSTOM_BASE_URL=http://localhost:4000 OPENAI_CUSTOM_API_KEY=sk-... \
       OPENAI_CUSTOM_MODELS=my-model EMBABEL_MODELS_DEFAULT_LLM=my-model
```

`make test`, `make test-live` and `make test-module` source `~/.config/env/llm.env` and export these
when that file exists. Install the repository's local hooks and skills once:

```bash
make setup          # pre-commit hooks, project skills, OpenSpec CLI
```

## Build and check

```bash
make help           # list the entry points
make build          # compile the reactor, tests skipped
make test           # the offline suite — no endpoint needed
make test-frontend  # the studio's Vitest suite
make lint           # the project's SpringChecks
```

One module at a time, and the frozen POC reactor:

```bash
make test-module MODULE=modules/studio
make test POC=1                         # or any target: POC=1 adds -Ppoc
make test-module MODULE=poc/poc-1-no-code-runtime
```

The split is physical: surefire runs the `*Test` units, failsafe runs the `*IT` integration tests at the
`verify` phase, and `make test` runs both. The tests that need a real model are integration tests by
definition: they carry `@Tag("live")`, are named `*IT`, and are excluded from `make test` by the pom's
`test.excludedGroups`. The `live` Maven profile is the only opt-in — it clears the exclusion and selects
the group together. Run them through the documented entry point:

```bash
make test-live      # needs ~/.config/env/llm.env; on a bare mvn: -Plive verify
```

Four measurement gates sit outside the everyday loop, each a manual target:

```bash
make coverage       # JaCoCo reports per module under target/site/jacoco — the opt-in coverage profile, like poc and live
make mutation       # PIT mutation analysis of the logic-dense core modules (spec-format, model-endpoints, spec-sources)
make bugs           # SpotBugs over the product modules, gated at High priority
make dead           # PMD unused-code scan over the product modules, report-only
```

## Run the first loop

Description → built agent spec → goal output, in one command:

```bash
./run-loop.sh "An agent spec that explains a topic in plain language and posts it as a background message" \
              "Explain how a coffee machine works"
```

Both arguments have defaults, so a bare `./run-loop.sh` works. `PLANNER` (default `GOAP`) and
`BUILDER_OUTPUT_DIR` (default `$PWD/built-specs`) are environment overrides.

## You should see

```
==> [0/2] Building modules to the local repo (mvn install -DskipTests)
==> [1/2] Builder — description: <your description>
    built agent spec: <absolute path under built-specs>
==> [2/2] No-code runtime — input: <your input> (planner=GOAP)
==> Loop complete.
```

`make test` and `make lint` end in `BUILD SUCCESS` with the reactor's modules listed. `make test-live`
adds the endpoint-driven tests.

## If … then …

- **`Missing model endpoint env vars: OPENAI_CUSTOM_BASE_URL …`** — the four variables are unset.
  Export them and re-run; `run-loop.sh` checks before spending anything.
- **`mvn test -Dgroups=live` ran nothing** — the default exclusion still applies, and live tests are
  failsafe `*IT`s that only run at `verify`. Opt in through the `live` profile: `mvn -Plive verify`,
  which is what `make test-live` passes.
- **A build fails on style before compiling** — Checkstyle runs in Maven's `validate` phase, so it
  fails `make build` and `make test` too. Read the *first* error; the reactor stops at the first
  failing module.
- **A port is already taken** — 8080 belongs to another local service here. The documented ports are
  18080 (POC 13's MCP server, the studio dev flow), 18081 (POC 19's llama.cpp container) and 18090
  (the A2A surface). Everything else takes `SERVER_PORT`.
- **A POC module is "not in the reactor"** — the POCs sit behind the `poc` profile. `POC=1` on a make
  target, `-Ppoc` on a bare `mvn`, or a `MODULE` under `poc/`.

## Where to look next

| Task | Page |
| --- | --- |
| Turn a sentence into a pack | [`build-a-pack.md`](build-a-pack.md) |
| Boot a runtime and run an exported goal | [`run-a-pack.md`](run-a-pack.md) |
| Drive the browser UI | [`operate-the-studio.md`](operate-the-studio.md) |
| Run an improvement loop | [`run-the-loop.md`](run-the-loop.md) |
| Build and run the images | [`build-and-run-containers.md`](build-and-run-containers.md) |
| Re-run a POC | [`rerun-a-poc.md`](rerun-a-poc.md) |
