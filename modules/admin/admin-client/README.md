# admin-client

The opt-in library a web-serving runtime installs to expose its own runs. A module that merely
depends on the jar registers nothing: `AdminClientAutoConfiguration` is conditional on
`embabel-smith.admin-client.enabled` with no `matchIfMissing`, and on a servlet web application.
Each host contributes its default at build time — the a2a flag pattern. The constraint that shapes
the whole install: in `process-aot` a `@ConditionalOnProperty` bean is decided **at build time**
and no runtime property source can add it back, so the push bean is unconditional inside the
enabled configuration and the server URL is its switch, not a second gate a native build could
freeze out.

The library depends on the platform's event SPI (`embabel-agent-api`, which brings
`spring-boot-starter` itself), on the `trace` module for the trace-store **contract only** — the
host contributes the store implementation — and on `spring-web` for the controller annotations and
the `RestClient` the push speaks. It names neither a starter nor an engine: it observes the
platform through its event SPI and reads the trace store through its contract, with no edge to the
runtime engine. Its native-image reachability metadata rides with the jar, and the CI native probe
asks the listing path of the compiled A2A image.

## What an enabled host serves

| Path | Method | What answers it |
| --- | --- | --- |
| `/api/admin/runs` | GET | the in-flight and recent runs as `RunEntry` records — the run id, the goal it ran, its status, its start time, and a refused run's reason |
| `/api/admin/runs/{runId}/steps` | GET | the steps one recorded run carries in the trace store, in execution order — empty when the run never reached a record, or the host has no trace store |

`RunStatus` is `RUNNING`, `COMPLETED`, `FAILED`, `TERMINATED` or `REFUSED`. The listing is built
from an `AgenticEventListener` ledger **plus a trace-store reader**: tier refusals and lifecycle
blocks throw before a run ever becomes a process, so an events-only ledger would silently miss
them. The recent window (100 finished runs) seeds from the trace store at boot, so completed
history survives a restart; a run whose action threw stays open in the ledger until the trace
store's abort proof closes it; seeded and refused entries carry the record's time, which has no
start time of its own.

## The push direction

With `server-url` and a runtime id configured, the runtime registers itself with that server and
POSTs a run-list snapshot to the server's `/api/admin/runs` every `push-interval` (5 s by
default) — the first push of a boot is the registration and goes out at once, so a runtime
announces itself without waiting for a cadence tick. The payload carries the runtime id, the
runtime's own address (`selfUrl`, which the registry fills into entries that carry no URL of their
own), and the listing in the same entry shape the pull serves — one contract both ways. The push
direction exists for connectivity asymmetry: the server cannot always reach the runtime (NAT,
firewall, a remote host), so the runtime can introduce itself.

With no server URL configured the runtime is pull-only — no scheduler is ever built, so no
outbound call can be. A blank runtime id defaults to `spring.application.name` and the port; a
host with no application name stays id-less and its pushes are disabled with a warning — the
server would refuse an id-less registration with a 400 anyway.

## Configuration

| Property | Default | Purpose |
| --- | --- | --- |
| `embabel-smith.admin-client.enabled` | — | the opt-in switch; the auto-configuration has no `matchIfMissing` |
| `embabel-smith.admin-client.server-url` | blank | the admin server to register with and push to; blank means pull-only |
| `embabel-smith.admin-client.runtime-id` | `spring.application.name:server.port` | the identity the registry merges by |
| `embabel-smith.admin-client.push-interval` | `5s` | the snapshot cadence |

## Hosts

Six runtime surfaces carry the dependency. The `runtime-a2a` and `runtime-a2ui` launchers and the
`runtime-msteams` and `runtime-copilotkit` `application.yml` files set the flag from
`EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`, default `true`; the `cli` and `tui` surfaces pin
`spring.main.web-application-type` to `none`, so the servlet-conditional client never loads there.
The A2UI surface's `ServesNothingBeyondTheSurfaceIT` names the listing endpoint as part of its
asserted surface rather than a leak past it.

## What the library deliberately is not

It is not an ops feed embedded inside a runtime — the ruling that settled the family's shape is
that the admin connects only to the runtimes' **standard served endpoints**, and this library is
the sanctioned runtime-side addition that makes a served surface sufficient. It carries no engine,
no A2A and no builder edge.

The full page is [`docs/architecture/admin.md`](../../../docs/architecture/admin.md)
§admin-client; the feature page is
[`.wiki/features/admin-surface.md`](../../../.wiki/features/admin-surface.md). The server side is
[`../admin-server/README.md`](../admin-server/README.md).
