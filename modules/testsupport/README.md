# testsupport

The shared test fixtures: the surfaces' contract tests cannot drift apart over what a
sidecar must answer or what a goal offering must contain, because both are defined once
here. Published as a test-jar and JDK-only, so it never puts a dependency on a consumer's
test classpath.

The module has no main sources at all — the fixtures live under `src/test/java` and the
`maven-jar-plugin` publishes them with its `test-jar` goal. The module runs no tests of
its own (`maven.test.skip.exec=true`; the fixture classes still compile, only the run is
skipped).

## SidecarStub

An in-process `com.sun.net.httpserver.HttpServer` sidecar for the remote-action contract
tests. It records what it received, so a test asserts the request the client actually
sent, and the count proves a refusal sent nothing rather than merely that the response
looked like one.

- Serves `GET /api/v1/actions` (the catalog) and `POST /api/v1/actions/execute`; anything
  else gets a 404. Both responses are programmable per endpoint (`respondToCatalog`,
  `respondToExecute`).
- Records `requestCount()`, `requestLines()` (one `METHOD /path` line each, so a test can
  name the endpoint it reached), and the last execute request body.
- `closedBaseUrl()` returns a URL whose port is bound by nobody, so connecting to it is
  refused rather than slow — a process that is not running.
- The path constants (`ACTIONS_PATH`, `EXECUTE_PATH`) are asserted equal to the client's
  own in `runtime-common`'s bridge test, so the stub and the clients speak to the same
  endpoints by construction rather than by agreement.

Consumers: `runtime-common` (`RemoteActionBridgeTest`) and `studio`
(`RemoteControllerTest`) — the two modules whose clients speak this contract.

## OfferingContract

The canonical pack library the surfaces' goal-offering filters are diffed against: one
healthy pack, one the lifecycle sidecar retired, one declaring the `shell` tool group.
Each surface builds the library into a fresh directory per reading and compares its
offering with `offeredUnder(tier)`:

| Tier | Goals offered |
|---|---|
| `STANDARD` | the healthy pack only — the retired one is out of the library, and the shell pack's tool group is beyond the tier |
| `HIGH` | the healthy pack beside the shell pack |

JDK-only and Spring-free: the test-jar rides on every surface's test classpath, which must
not gain a dependency from it. The retired pack's `lifecycle.yml` mirrors the runtime's
`LifecycleSidecar` by file name and content, because the test-jar cannot name runtime
types — the runtime is not a dependency of this module in any scope.

Consumers: `runtime-a2ui` and `runtime-cli` (each an `OfferingAgreementTest`).

## How consumers declare it

```xml
<dependency>
    <groupId>org.iromu.embabel.smith</groupId>
    <artifactId>testsupport</artifactId>
    <version>${project.version}</version>
    <type>test-jar</type>
    <scope>test</scope>
</dependency>
```

The version is restated rather than managed: the root's managed entry for this artifact
is keyed on the default type, and Maven matches a managed dependency on its type and
classifier too. Consumers, all at test scope: `runtime-common`, `runtime-cli`,
`runtime-a2ui`, `studio`.

## What this is not

- It ships no production artifact and runs no tests of its own.
- It is not a test framework — no assertions, no runners; two fixture classes.
- It carries no third-party dependency, so no consumer's test classpath gains one from
  it.

## Detail

- [docs/architecture/modules.md](../../docs/architecture/modules.md) — where the module
  sits, and the test gating taxonomy its fixtures serve.
