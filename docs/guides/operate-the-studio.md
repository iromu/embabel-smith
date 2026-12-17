# Operate the studio

Start the studio, point it at sources and storage, and know what each route is for.

Mechanism: [`../architecture/studio.md`](../architecture/studio.md) — the two module rules, the route
table's backing classes, storage rebinding, the layout contract.

## Prerequisites

- JDK 25 and Node for the frontend build.
- Docker, only for the development Postgres. The studio is designed to run without a database.
- A model endpoint for the model-backed panes; the studio boots and serves without one.

## Start it

Build the SPA into the app's `static/` directory, then run the app:

```bash
cd modules/studio/frontend && npm install && npm run build
cd ../.. && mvn -pl modules/studio spring-boot:run
```

The Vite build emits into `src/main/resources/static`, so the app serves the UI at `/` and the API under
`/api`. With 8080 taken by another local service:

```bash
SERVER_PORT=18080 mvn -pl modules/studio spring-boot:run
```

For the hot-reload flow, run the app on 18080 and start the Vite dev server with the same
`SERVER_PORT` — its `/api` proxy follows that variable rather than assuming 8080:

```bash
SERVER_PORT=18080 npm run dev   # http://localhost:5173, proxying /api to 18080
npm run typecheck      # vue-tsc --noEmit
npm test               # vitest
make layout-check      # the browser layout contract over five routes; BASE= defaults to :5173
```

`make layout-check` prints `skipped: <reason>` and exits non-zero when Chrome is absent or the base is
unreachable, so it cannot report a quiet pass it did not run. Its base must be the Vite dev server —
port 8080 serves a stale prebuilt bundle.

## Ports

| Port | What |
| --- | --- |
| 8080 | the studio's default `SERVER_PORT` |
| 18080 | the hot-reload flow's app port; the dev server's `/api` proxy follows its own `SERVER_PORT`, defaulting to 8080 |
| 5173 | the Vite dev server |
| 5433 | the development Postgres's host port |

The studio serves no A2A surface. That hosting lives in `runtime-a2a`, the dedicated
surface module — `make run-a2a` serves it on 18090 — and the studio keeps only its own `/api`
handlers.

## The development Postgres

The default profile is `local`, and the gitignored `application-local.yaml` — on a fresh clone, copy
`application-local.sample.yaml` to it first — is what turns on `spring.docker.compose` against
`./docker/docker-compose-infra.yml`, so with the file in place a plain dev run starts the database
itself; without it, Boot comes up with storage unbound. Start it by hand the same way:

```bash
docker compose -f docker/docker-compose-infra.yml up -d
```

It serves `postgres:16` as `embabel-smith-studio-postgres` on host port 5433 (container port 5432, so it
coexists with a Postgres on the conventional one), user, password and database all `embabel_smith`, on
the named volume `studio-pgdata`. Data survives `docker compose down`; `down -v` removes it.

A failure to bring the container up does not kill the boot — the studio degrades to unbound storage.

## What each route is for

The studio boots onto a start screen — author a spec, open a stored pack, or continue to the canvas;
nothing opens by itself. The routes:

| Route | Use it to |
| --- | --- |
| `/`, `/process` | describe → generate → edit the flow → dry-run → publish |
| `/run` | pick a source and goal, submit an input, read the goal output |
| `/author` | build an agent spec or a skill from a description or uploaded documents, and publish it to a source |
| `/compose` | chain packs into one flow and export the composite |
| `/eval` | score a pack over its tasks and refine the prompt from failures |
| `/lifecycle` | read each pack's lifecycle state and content-hash drift |
| `/security` | run the install-time static scan against a pack |
| `/trust` | check a pack's tool groups against a trust tier |
| `/traces` | read a pack's recent runs, newest first, with per-step drill-down |
| `/improve` | run the loop, approve or reject held candidates |
| `/retrieve` | rank a source's packs for a query |
| `/remote` | probe the sidecars this installation configured and run one of their actions |
| `/scale` | nothing — a POC-only stub with no controller behind it |

The rail's **Build** button opens `/author`; the remaining panes are reached by deep link.

## Switch storage

Bind it from the studio's Settings rail button — the same panel holds the model layer and the price
map — or over the API:

```bash
curl -s http://localhost:8080/api/storage-settings
curl -s -X PUT http://localhost:8080/api/storage-settings \
  -H 'Content-Type: application/json' \
  -d '{"url":"jdbc:postgresql://localhost:5433/embabel_smith","user":"embabel_smith","password":"embabel_smith"}'
```

`PUT` validates the connection and rebinds live. Settings persist in `~/.embabel-smith/studio/storage.json`
(mode `0600`), because they configure the database and so cannot live in it. Startup resolution order is
that document, then the `embabel-smith.studio.storage.url` property, then unbound. Trace backends are
`jsonl` (default), `postgres-same` or `postgres-separate`.

Unbound is a supported state: listing endpoints return empty and writes report storage not configured.

## With no model configured

The application boots and every disk-backed pane works. Model-backed actions return a structured
`MODEL_NOT_CONFIGURED` that the UI renders as a banner naming the provider the environment resolved to
and the variables still outstanding. Check before a pane spends a run discovering it:

```bash
curl -s http://localhost:8080/api/status    # endpoint resolved? which default model?
curl -s http://localhost:8080/api/models    # the names the model pickers offer
```

## If … then …

- **`/` serves 404 while `/api` works** — the frontend was never built into the app. Run
  `npm run build` in `modules/studio/frontend`.
- **A model-backed pane shows the banner although you set a key** — an ambient `OPENAI_API_KEY` or
  `ANTHROPIC_API_KEY` registers that provider too, and a leftover `OPENAI_CUSTOM_*` wins the gate while
  hiding the gateway's other models. Unset, don't empty: an empty value reaches the SDK as an empty key
  or an empty host.
- **The boot logs a Compose failure** — a container could not start (a taken port is the usual cause).
  Storage stays unbound and the studio stays usable.
- **`/api/sources` answers `[]`** — set `EMBABEL_SMITH_SOURCE` to a comma-separated list of
  `folder:<path>` / `git:<url>[#ref]` sources.
- **The loop refuses to publish** — `embabel-smith.studio.improve-source` is empty with no source configured.
  Naming one is what the refusal asks for; the loop never defaults the destination to the temporary
  directory.
- **`/scale` shows a disabled badge** — by design. What it displays is a benchmark, not a capability.
