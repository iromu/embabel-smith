# admin/

The administration surface family — the operator's read-only window into a fleet of Embabel Smith
runtimes, the way Spring Boot Admin is for a fleet of Spring apps: register runtimes, see what they
serve, and watch their runs flow as they happen.

Two halves of one contract ship from this family: `admin-client`, the library a web-serving runtime
installs to expose its own runs, and `admin-server`, the application an operator runs to register
runtimes and watch them. The server depends on the client for the run-entry types — a single
producer/consumer pair, so there is no third contract module. GAVs are
`org.iromu.embabel.smith.admin:{admin-client,admin-server}`; the product names
`embabel-smith-admin-{client,server}` stay for native images and docker tags.

## What the POM enforces

The family aggregator adds no enforcer rule of its own — the module-wide `ban-poc-dependencies`
from `modules/` covers it. The family's discipline lives in its dependency shape: neither module
carries an edge to `runtime-common`, the builder or the studio, because the family observes the
platform and runs no engine — its footprint is smaller than the studio's. The one internal edge is
server → client.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `admin-client` | the opt-in library a web-serving runtime installs: an event ledger and a trace reader behind one listing endpoint, plus a configurable push that registers the runtime with an admin server and snapshots its run list to it | [README](admin-client/README.md) | [`docs/architecture/admin.md`](../../docs/architecture/admin.md) §admin-client |
| `admin-server` | the application an operator runs: registers runtimes by URL and by self-registration, probes them for inventory and health, pulls their run listings, and follows their runs over the platform's buffered event stream — read-only, pinned by IT | [README](admin-server/README.md) | [`docs/architecture/admin.md`](../../docs/architecture/admin.md) §admin-server |

The durable reference for the family is [`docs/architecture/admin.md`](../../docs/architecture/admin.md);
the feature page is [`.wiki/features/admin-surface.md`](../../.wiki/features/admin-surface.md).
