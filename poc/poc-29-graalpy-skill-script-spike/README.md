# POC 29 — GraalPy as an in-JVM skill-script engine (spike)

POC 26 proved the JavaScript half of the skill-script seam: `scripts/*.js` runs inside the agent's
own JVM on embedded GraalJS, no Node, no Docker. The Python half is the same SPI
(`ScriptLanguage.PYTHON`, `.py` files) with no in-JVM runner — the catalog's two `.py` scripts
(`workspace-inventory`, `release-notes`) only run under the `process`/`docker`/`podman` engines,
which need `python3` on the host. This spike measures whether GraalPy 25.6.5.1 — the exact line the
root pom pins — closes that half the same way, and pre-registers the verdict criteria before the
first measurement (design D4 in the OpenSpec change `poc-29-graalpy-skill-script-spike`; the folder
was purged on 2026-12-15 and the design survives in git history).

**Verdict: A — build the engine. JVM-only.** All three gates green; probe 4 classifies the
follow-up's scope as **EMULATE** (the catalog scripts can run unmodified). The native-image gap is
real and stays open: GraalPy-in-native-image is unmerged upstream, so the shipped native binaries
must refuse a `graalpy` engine choice.

Run it: `JAVA_HOME=<zulu-25> ./mvnw -Ppoc -pl poc/poc-29-graalpy-skill-script-spike test` — the
four probes are JUnit tests, each one a real script executed through the shape it measures. The
durable record is [`evidence/probe-run.log`](evidence/probe-run.log) (`target/` wipes erase
measurement artifacts).

## How it works

```mermaid
flowchart LR
    H[ProbeHarness<br/>daemon thread<br/>+ outer timeout] --> P1[Probe 1 embed<br/>GraalPyProbeTest<br/>3 entry-point attempts]
    P1 --> P2[Probe 2 cold cost<br/>5 fresh Contexts<br/>+ warm re-run]
    P2 --> P3[Probe 3 limits<br/>statementLimit<br/>+ watchdog close]
    P3 --> P4[Probe 4 guest contract<br/>os.environ introspection<br/>+ StagedDirFileSystem scoped IO]
    P4 --> V{Verdict<br/>pre-registered<br/>criteria D4}
```

Every probe body runs on a daemon thread under an outer timeout, so a deadlocked GraalPy context is
a measured `DEADLOCKED` outcome instead of a hung build. The probes share one lazily-resolved entry
point: attempt A is `Context.newBuilder("python")` with the GraalJS engine's full hardening set
(`HostAccess.EXPLICIT`, no host-class lookup, no threads/processes/native access,
`EnvironmentAccess.NONE`, `allowIO(false)`), attempt B is the same hardening over
`GraalPyResources.contextBuilder()`, attempt C is `GraalPyResources` with no hardening. Attempts
are cached, so probe order cannot change a number.

## Measured results

Final run 2026-12-14, Zulu OpenJDK 25 (`Zulu25.28+85-CA`), GraalPy `25.6.5.1`
(`org.graalvm.polyglot:python` + `python-embedding` test-scoped), 6/6 tests green in ~7.7 s.

| probe | gate | measured |
| --- | --- | --- |
| 1 — embed + evaluate | some entry point evaluates a script, no venv init | **A works** (222 ms warm JVM; ~2.4 s in a cold `java` process — median of 3 fresh JVMs, 2403/2397/2352 ms); B and C **fail in 0–5 ms**: `Could not find VirtualFileSystem metadata … org.graalvm.python.vfs/fileslist.txt` — the documented `GraalPyResources` entry point is broken at 25.6.5.1 on this Maven line. Python 3.13 stdlib resolves from `python-resources` with no virtualenv |
| 2 — cold cost | median cold total ≤ 5 000 ms watchdog budget | **median 286 ms** (iterations 495/334/286/239/249 ms); Context build ~0 ms — the cost is the first stdlib import; warm re-run on a live context: **0 ms** |
| 3 — limits | statementLimit trips, classified resource-exhaustion before cancellation; watchdog ends a hung run | limit (100 000 statements) trips in ~3.0 s with `isResourceExhausted=true` **and** `isCancelled=true` — the same trap as GraalJS: test resource-exhaustion first or the limit is mislabelled a timeout. Watchdog `close(true)` at 800 ms ends the infinite loop, run returns at **803 ms** — no GIL deadlock |
| 4 — guest contract | scope input for the follow-up | **EMULATE.** Under the hardening set `os.environ` is GraalPy's `_Environ` with exactly one key (`UNSAFE_PYO3_SKIP_VERSION_CHECK`), no `PATH`/`HOME` leak, **writable guest-side**; guest file IO is refused (`PermissionError`). With `INPUT_DIR` injected and IO scoped to a staged directory, the `inventory.py` pattern lists and reads the staged file unmodified |

## The traps a follow-up engine inherits

1. **Use the bare builder, not `GraalPyResources`.** The `python-embedding` artifact's vfs
   metadata (`org.graalvm.python.vfs/fileslist.txt`) is missing at 25.6.5.1; both documented entry
   points die at context build. `Context.newBuilder("python")` works and accepts the full hardening
   set — the hardened path is the viable one, so the engine's security story is not weakened.
2. **A scoped `FileSystem` must be wrapped.** `IOAccess.newBuilder().fileSystem(custom)` alone
   starves GraalPy's internal resource loading — `import pathlib` then fails with
   `ModuleNotFoundError` while `import os` (bootstrap module) still works. The wrapper is
   `FileSystem.allowInternalResourceAccess(custom)`. Also, `allowHostFileAccess` and `fileSystem`
   are mutually exclusive on the builder.
3. **Classification order carries over verbatim.** The statement limit cancels too; the engine must
   test `isResourceExhausted()` before `isCancelled()` (design D5's watchdog kill passed, so the
   GraalJS engine's watchdog shape ports unchanged).
4. **JVM-only until upstream lands.** `oracle/graalpython` #720 (Micronaut embedding fix) and #898
   (native-image PolyBench guest VM) were both still closed-unmerged at the 2026-12-14 re-check;
   #464 (numpy in a static native image) was closed *not planned*. The native binaries must refuse
   a `graalpy` choice, and the follow-up re-checks upstream at implementation time.

## Conclusion

**Verdict A against the pre-registered criteria** — the hypothesis "GraalPy can run a skill's
`.py` in-JVM the way GraalJS runs `.js`, on a plain JDK" is **proven for the JVM path, with the
native-image gap open**. This POC addresses no claim of `docs/04-poc-run-results.md` §2; it extends
the C11 skill-scripts line (POC 26, §7.4) with the Python follow-up question, and the verdict is
recorded in [§7.8](../../docs/research/04-poc-run-results.md).

Numbers that carry the verdict: hardened bare builder evaluates Python 3.13 with no venv (222 ms
warm, ~2.4 s cold-JVM first context — median of 3 fresh JVMs); median per-run cold cost 286 ms against a 5 000 ms budget
(17× margin), warm re-run 0 ms; statement limit and watchdog behave exactly as the GraalJS engine
expects; `INPUT_DIR` emulatable in-JVM with scoped IO, catalog scripts unmodified.

Honest limits: interpreter-only on a plain JDK — GraalPy's own docs put pure-Python-without-JIT at
~4× slower than CPython, and this spike measured in-JVM cost, not a CPython comparison; the
~2.4 s first context in a cold JVM is a real first-run latency even though every gate passed;
GraalPy's `pip` is restricted (no arbitrary CPython wheels, C extensions must be rebuilt through
GraalPy's pip) — out of scope here, and a follow-up choosing A must answer which packages real
skill scripts need; as with POC 26, the hardening set is *hardened, not a boundary* against a
determined guest — untrusted scripts belong in the Docker/Podman engines.

Shared section: none — this spike joins no same-hypothesis group. Evidence:
[`evidence/probe-run.log`](evidence/probe-run.log) (all runs — the two probe-harness bug
iterations, the final green run, and the cold-JVM smoke re-measurement whose source is
[`evidence/ColdSmoke.java`](evidence/ColdSmoke.java) — all timestamped). Follow-up: the engine itself lands as its own OpenSpec change with the
spec delta, the scoped-IO wrapper, and the native refusal wired through `ScriptEngineConfig`.
