# Skill scripts

A generated skill may carry `scripts/*.js` beside its `SKILL.md`. Those scripts run under two hosts:
the builder's own JVM on embedded GraalJS, and — once a reader copies the published folder out —
whatever `node` that reader has. The in-JVM engine has no `require`; Node has no `args` global. A
script written for one host fails on the other.

**Write plain ECMAScript against the CLI-shaped surface below, feature-detect anything above it, and
the same file runs on either host.**

## The two hosts

| Host | What it is | What it adds |
| --- | --- | --- |
| `GraalJsSkillScriptExecutionEngine` | GraalJS as a Java library inside the builder's JVM — no Node, no container, no GraalVM distribution | `args`, `stdin`, `readFile`, `writeFile`; denies files, environment, network, threads, processes, host classes |
| `node` on a reader's machine | the ordinary way to run a `.js` file | `require`, `module`, `__dirname`, `Buffer`, timers, `fetch`, the npm ecosystem |

The engine is off by default. `SkillScriptEngineConfiguration.ENABLED_PROPERTY` is
`embabel-smith.builder.skill-scripts.enabled`, and `@ConditionalOnProperty(havingValue = "true")` means an
unset property leaves Embabel's default engine in place — it claims no language and offers no script
tool at all. Installing the engine *adds* tools to a build, so it is an explicit decision rather than
a classpath accident ([`builder.md`](../architecture/builder.md) §Build targets). It is switched on with a JVM system
property, not a flag — `EMBABEL_SMITH_JAVA_OPTS=-Dembabel-smith.builder.skill-scripts.enabled=true` — so `--help` cannot
show it.

Node is not a supported deployment target. It still constrains the surface, because a script is the
one part of a published skill a reader can run by hand, because the `ProcessSkillScriptExecutionEngine`
Embabel ships spawns `node` for the same files, and because a script that runs under Node is a script
whose behaviour was not decided by an embedding accident.

## The surface a script is given

`GraalJsSkillScriptExecutionEngine`'s prologue — `BASE_PROLOGUE`, plus `FETCH_PROLOGUE` when the host hands
it a non-empty allowed-domain list — evaluates a handful of globals into a fresh `Context`
before the script body. `args` and `stdin` are bound as real guest values — a JS array, not a
host-list proxy, so `args.join(',')` works — and the rest are defined guest-side, so the only host
object reachable from a script is its `Bridge`.

| Global | Value | Under `node` |
| --- | --- | --- |
| `args` | the arguments the model passed, as a string array | not defined — use `process.argv.slice(2)` |
| `stdin` | the piped input as a string, `""` when there was none | not defined — read fd 0 |
| `console.log` / `.error` / `.warn` | captured; `log` to stdout, `error`/`warn` to stderr | same |
| `process.argv` | the same array as `args` | `[execPath, scriptPath, …]` |
| `process.env` | `{}` — the host environment is not for the script | the real environment |
| `process.exit(code)` | stops the script, reports `code`, is *not* an error | same |
| `readFile(name)` | a file staged for the run, or a file of the skill's own folder | not defined |
| `writeFile(name, content)` | into this run's output directory, returned as artifacts | not defined |

Absent, all of it: `require`, `module`, `__dirname`, `Buffer`, `setTimeout`, `setInterval`,
`queueMicrotask`, `performance`, `TextEncoder`, `TextDecoder`, `URL`, `URLSearchParams`,
`structuredClone`, `AbortController`, `crypto`, `console.table`, `process.cwd`,
`process.platform`, `process.stdout`. Each is absent because the sandbox denies the capability behind
it, not because GraalJS lacks it — the `Context` is built with `allowIO(false)`,
`allowEnvironmentAccess(NONE)`, `allowCreateProcess(false)`, `allowCreateThread(false)`,
`allowNativeAccess(false)`, `allowHostClassLookup(name -> false)` and `HostAccess.EXPLICIT`. The one
capability the engine can add back is `fetch`, and only sandboxed: a non-empty allowed-domain list
installs a guest-side `fetch` whose requests are refused for any host outside the list, under a per-request
ceiling, while an empty list — what an ordinary build installs — defines no `fetch` at all, which a script
sees as `typeof fetch !== "function"`.

A script that reaches for a denied global fails with a `TypeError` naming it, which the model sees as
tool output. No failure puts a Java stack into a prompt.

### Four budgets

| Budget | Default | When it trips |
| --- | --- | --- |
| wall clock | 5 000 ms | a watchdog cancels the `Context`; reported as a time-limit failure |
| guest statements | 25 000 000 | deterministic, and the one that holds on a loaded machine |
| captured output | 100 000 chars, stdout plus stderr | the rest is dropped with a truncation marker |
| script size | 512 000 bytes | refused in `validate`, before any context is built |

The statement budget is a real ceiling: a 100 000-iteration loop hits it in the engine while Node runs
the same loop (POC 26, [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md)). Write work
that finishes; do not write a script that streams a million rows.

### `.js` is a script, `.mjs` is a module

`scriptSource()` compiles `.mjs` with MIME type `application/javascript+module`, which grants
`import`, `export` and top-level `await`. A `.js` file compiles as a plain script, matching how a CLI
file behaves under Node. Module mode buys syntax, not reach.

## The portability surface

Three arms: Node v26.13.1, and GraalJS on the two lines this repository builds with — `25.6.5.1`,
the root-managed pair every shipped module resolves, and `25.4.4.1.1`, the frozen `poc/` line POC 26
measured against. The GraalJS arms run interpreter-only on a stock JDK 25, the configuration the
engine is designed for.

| Surface | node 26 | GraalJS 25.6.5.1 | GraalJS 25.4.4.1.1 |
| --- | :---: | :---: | :---: |
| ES2022 `Array.at`, class fields, static blocks, `WeakRef`, `BigInt` | ✓ | ✓ | ✓ |
| ES2023 `findLast` · ES2024 `Object.groupBy` · ES2025 iterator helpers | ✓ | ✓ | ✓ |
| `Intl.Segmenter`, `NumberFormat`, `DateTimeFormat`, `Collator` | ✓ | ✓ | ✓ |
| `String.replaceAll`, `Array.toSorted`, `RegExp` `hasIndices`, `Error.cause` | ✓ | ✓ | ✓ |
| ES2026 `Iterator.concat`, `Array.fromAsync`, `Error.isError`, `Map`/`WeakMap.getOrInsert*`, `Uint8Array.toBase64`, `JSON.rawJSON`, `JSON.parse` source arg | ✓ | ✓ | ✓ |
| ES2026 `Math.sumPrecise` | ✗ | ✓ | ✓ |
| ES2026 `Float16Array` | ✓ | ✓ | ✓ |
| `Temporal` | ✓ | ✗ | ✗ |
| `Atomics`, `SharedArrayBuffer` (present; no threads to share them with) | ✓ | ✓ | ✓ |
| `console.log`/`error`, `process.argv`/`exit`/`env` | ✓ | ✓ | ✓ |
| `Worker` | ✗ | ✗ | ✗ |
| `require`, `module`, `__dirname`, `Buffer`, timers, `performance`, `TextEncoder`/`TextDecoder`, `URL`, `structuredClone`, `AbortController`, `crypto`, `fetch`, `console.table`, `process.cwd`/`platform`/`stdout`/`nextTick` | ✓ | ✗ | ✗ |
| `args`, `stdin`, `readFile`, `writeFile`, `Java` | ✗ | ✓ | ✓ |

- **The ES2026 row used to be a version accident; the bump ended it.** The pre-bump shipped pin,
  GraalJS 25.0.2, rejected the option outright — `--js.ecmascript-version=2026` failed with *"Supported
  values are 5 to 16 or 2015 to 2025"* — so the shipped builder's ceiling was ES2025 and no
  configuration lifted it. The shipping line is now 25.6.5.1: it accepts the 2026 pin, and the shipped
  engine — driven directly, not through a reimplementation — carries all fourteen of POC 26's ES2026
  probes, 14/14 re-measured 2026-12-13, the same count
  [14/14](../../poc/poc-26-graaljs-skill-scripts/README.md) records on the frozen 25.4.4.1.1 line.
- **Node is not a superset.** Node 26 lacks `Math.sumPrecise`, the headline ES2026 numeric feature,
  while the newer GraalJS has it. No host's feature list can simply be targeted.
- **Write to ES2022–ES2025**, which every arm has, and feature-detect anything above it.
  `--js.ecmascript-version` lets a *host* pin the level (GraalVM's production guidance is to pin a
  finalized edition); a *script* cannot rely on the host having turned it.

## Rules

### 1. One file. No imports.

Module syntax exists in `.mjs`; module *resolution* does not, because resolving a sibling is a
filesystem read and the sandbox denies filesystem reads. Two files in the same directory:

```js
import { MARKER } from "./b.js";        // node: works
                                         // engine: Error: Operation is not allowed for: b.js
import fs from "node:fs";               // node: works
                                         // engine: Error reading module 'node:fs' … Socket IO is not allowed
const x = await Promise.resolve(42);    // works on both, in .mjs
```

A skill script is one self-contained file, and a second script under `scripts/` is a second tool, not
a library — shared helpers get duplicated or the skill gets two tools. Top-level `await` is the one
module-only feature that is genuinely portable.

### 2. Read input from the three named doors, in this order

```js
function argv() {
  if (typeof args === 'object' && args !== null) return args;
  return Array.isArray(process.argv) ? process.argv.slice(2) : [];
}

function readInput(flags) {
  if (typeof stdin === 'string' && stdin.trim() !== '') return stdin;
  if (typeof flags.file === 'string' && typeof readFile === 'function') return readFile(flags.file);
  if (typeof require === 'function') {
    // Node has no `stdin` global; fd 0 is the pipe.
    try { return require('node:fs').readFileSync(0, 'utf8'); } catch (ignored) { return ''; }
  }
  return '';
}
```

Three doors covers every caller: the model's `stdin`, a staged or in-skill file through `readFile`, a
shell pipe under Node. Each door is tested for existence before use, so the block is inert on the host
that lacks it — that is the portability technique.

### 3. Exit code and stderr are the contract

`stdout` is the payload the model quotes; `stderr` is one line a human can act on; the exit code is how
a rule refusal reaches the agent loop. `process.exit(2)` is control flow, not a failure — the engine
unwinds a `ScriptExit` and reports a *success* carrying that code, as a CLI does.

One divergence has no workaround except discipline: the engine reads a script's completion value as its
exit code, so a script whose last statement evaluates to a non-zero integer exits with that number in
the JVM and with `0` under Node — a file ending in `42` exits `42` in the engine and `0` under Node, and
a `main()` that returns `7` exits `7` in the engine. End the file with a call returning `undefined`, and
say the exit code out loud with `process.exit` when you mean one.

```js
function fail(message, code) {
  console.error(message);
  process.exit(code);
}
```

### 4. Feature-detect the standard library, never assume it

The guard is one line; the fallback does the work. Each pair below gives the same answer on every arm.

```js
// Exact sums. reduce() drifts; sumPrecise does not.
function sumExact(values) {
  if (typeof Math.sumPrecise === 'function') return Math.sumPrecise(values);
  return values.reduce((cents, v) => cents + Math.round(v * 100), 0) / 100;
}

// Grouping.
function groupBy(rows, key) {
  if (typeof Object.groupBy === 'function') return Object.groupBy(rows, (r) => r[key]);
  const out = {};
  for (const row of rows) (out[row[key]] = out[row[key]] || []).push(row);
  return out;
}

// base64 without Buffer and without TextEncoder.
function toBase64(text) {
  if (typeof Uint8Array.prototype.toBase64 === 'function') return new Uint8Array(utf8(text)).toBase64();
  /* … 12 lines of the same arithmetic by hand … */
}

// A cross-realm error test — the only reliable one inside a catch.
function isError(value) {
  if (typeof Error.isError === 'function') return Error.isError(value);
  return Object.prototype.toString.call(value) === '[object Error]' || value instanceof Error;
}
```

The fallbacks are not ceremony: the pre-bump shipped pin, 25.0.2, lacked `Math.sumPrecise`,
`Iterator.concat`, `Error.isError`, `Map.getOrInsertComputed`, `Uint8Array.toBase64` and
`JSON.rawJSON` alike, so there the guard branch was the one that runs — and Node 26 still lacks
`Math.sumPrecise`, so a script shared with Node takes the guard branch there even where GraalJS has
the feature. Without a fallback a script fails with a `TypeError: … is not a function` that reads
like a bug in the script.

Iterator helpers exist on every arm, so a script may be built around generators and lazy pipelines:

```js
function* lines(source) {
  let start = 0;
  for (let i = 0; i < source.length; i++) {
    if (source[i] === '\n') { yield source.slice(start, i); start = i + 1; }
  }
  if (start < source.length) yield source.slice(start);
}

const firstThree = Array.from(lines(text))[Symbol.iterator]().take(3).toArray();
```

Tagged templates, classes with private fields, `Map`/`Set` algebra, generators, `BigInt` for exact
ratios and `Intl` for locale-aware formatting are all inside the shared surface:

```js
const csv = (strings, ...values) =>
  strings.reduce((acc, chunk, i) => {
    if (i >= values.length) return acc + chunk;
    const raw = values[i] == null ? '' : String(values[i]);
    return acc + chunk + (/[",\n]/.test(raw) ? '"' + raw.replaceAll('"', '""') + '"' : raw);
  }, '');

const pct = (part, whole) =>
  (typeof 1n !== 'bigint') ? (part / whole) * 100
                           : Number((BigInt(part) * 10000n) / BigInt(whole)) / 100;
```

### 5. No waiting, no streaming, no children

`setTimeout` and `setInterval` do not exist in an embedded `Context` — GraalVM's documented boundary
between the `node` launcher and a Java embedding, not this engine's choice. Promises and `await` work;
anything needing a timer queue does not. Sockets, subprocesses and threads are denied outright, and `fetch`
is absent unless the host installed an allowed-domain list (an ordinary build installs none). A script does
one bounded piece of synchronous-ish work and returns; retry with backoff,
polling and concurrency are the agent's problem.

`Date.now()` exists and is the one source of nondeterminism left on the surface, and the improvement
loop compares runs. Derive timestamps from the input unless the answer genuinely depends on now.

### 6. Files by name, and write only artifacts

`readFile` answers for a file staged for the run (matched by basename) or a file inside the skill's own
folder; anything else is refused with the list of what *was* staged, rather than resolved. `writeFile`
strips any path and writes into a fresh per-run output directory whose contents come back as
`ScriptArtifact`s. A script cannot write into the skill it came from. Pass names, not paths, and never
build a path from model-supplied text.

### 7. Numbers: cents, strings, or nothing

Money is integer cents or `Math.sumPrecise` — rule 4, where the fallback is the cents path. Identifiers
wider than a double (ledger accounts, 20-digit order ids) travel as **strings**: `JSON.rawJSON` keeps
them raw on the shipping line and on Node, while on the pre-bump 25.0.2 pin the fallback either loses
digits or changes the JSON's type: the same `serializeLedger` emitted `91827364550123456789` under
Node and `"91827364550123456789"` under that engine's fallback. Quote them everywhere and the
question does not arise.

### 8. Stay inside the budgets

Five seconds and 25 million statements is generous for parse-and-compute work and tight for anything
iterative over a large corpus. Bound every loop, cap every excerpt, and prefer a capped summary with a
pointer over printing everything — output beyond 100 000 characters is truncated mid-stream, and a
truncated JSON is worse than a short one.

### 9. Fail in a way the model can use

Validate the input and refuse with a message naming the argument to fix. The `SKILL.md` body is to state
the rules the script enforces — `generate_skill.jinja` says so: *"state the rules the script enforces so a
non-zero exit is intelligible, and never tell the agent to work the figures out itself as a fallback."*
A script that dies with `TypeError: undefined is not an object` gives the model nothing to act on and
invites the fallback that prompt forbids.

## Reference script

This file assembles the rules above. It produces byte-identical stdout and identical exit codes under
Node 26 and under the engine on both version arms, across four scenarios.

```js
const VAT_RATE = { goods: 0, freight: 21, services: 21 };
const DISCOUNT_LIMIT = 15;
const CENTS = 100;

function argv() {
  if (typeof args === 'object' && args !== null) return args;
  return Array.isArray(process.argv) ? process.argv.slice(2) : [];
}

function parseArgs(tokens) {
  const flags = {}, positional = [];
  for (let i = 0; i < tokens.length; i++) {
    const token = String(tokens[i]);
    if (!token.startsWith('--')) { positional.push(token); continue; }
    const eq = token.indexOf('=');
    if (eq >= 0) { flags[token.slice(2, eq)] = token.slice(eq + 1); continue; }
    const next = tokens[i + 1];
    if (next === undefined || String(next).startsWith('--')) flags[token.slice(2)] = true;
    else { flags[token.slice(2)] = String(next); i++; }
  }
  return { flags, positional };
}

function readInput(flags) {
  if (typeof stdin === 'string' && stdin.trim() !== '') return stdin;
  if (typeof flags.file === 'string' && typeof readFile === 'function') return readFile(flags.file);
  if (typeof require === 'function') {
    try { return require('node:fs').readFileSync(0, 'utf8'); } catch (ignored) { return ''; }
  }
  return '';
}

function sumExact(values) {
  if (typeof Math.sumPrecise === 'function') return Math.sumPrecise(values);
  return values.reduce((cents, v) => cents + Math.round(v * CENTS), 0) / CENTS;
}
const roundCents = (v) => Math.round(v * CENTS) / CENTS;

function groupBy(rows, key) {
  if (typeof Object.groupBy === 'function') return Object.groupBy(rows, (r) => r[key]);
  const out = {};
  for (const row of rows) (out[row[key]] = out[row[key]] || []).push(row);
  return out;
}

function fail(message, code) { console.error(message); process.exit(code); }

// The rule-4 helper: Uint8Array.toBase64 where present, the same arithmetic by hand where not.
function toBase64(text) {
  const bytes = [];
  for (const ch of String(text)) {
    const cp = ch.codePointAt(0);
    if (cp < 0x80) bytes.push(cp);
    else if (cp < 0x800) bytes.push(0xc0 | (cp >> 6), 0x80 | (cp & 63));
    else if (cp < 0x10000) bytes.push(0xe0 | (cp >> 12), 0x80 | ((cp >> 6) & 63), 0x80 | (cp & 63));
    else bytes.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 63), 0x80 | ((cp >> 6) & 63), 0x80 | (cp & 63));
  }
  if (typeof Uint8Array.prototype.toBase64 === 'function') return new Uint8Array(bytes).toBase64();
  const B = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  let out = '';
  for (let i = 0; i < bytes.length; i += 3) {
    const n = (bytes[i] << 16) | ((bytes[i + 1] || 0) << 8) | (bytes[i + 2] || 0);
    const rest = bytes.length - i;
    out += B[(n >> 18) & 63] + B[(n >> 12) & 63] + (rest > 1 ? B[(n >> 6) & 63] : '=') + (rest > 2 ? B[n & 63] : '=');
  }
  return out;
}

function main() {
  const { flags } = parseArgs(argv());
  const raw = readInput(flags);
  if (raw.trim() === '') fail('no invoice on stdin and no --file that this run can read', 2);

  let invoice;
  try { invoice = JSON.parse(raw); }
  catch (error) { fail('stdin is not JSON: ' + (error.message || error), 2); }

  const lines = Array.isArray(invoice.lines) ? invoice.lines : [];
  if (lines.length === 0) fail('invoice has no lines', 2);
  const unknown = lines.filter((l) => !(l.category in VAT_RATE));
  if (unknown.length > 0) fail('unknown category: ' + unknown[0].category, 3);

  const discount = Number(invoice.discountPercent || 0);
  if (discount > DISCOUNT_LIMIT && !flags.approval) {
    fail('a ' + discount + '% discount needs an --approval=<who> argument', 4);
  }

  const byCategory = groupBy(lines, 'category');
  const netByCategory = {}, vatByCategory = {}, checksumParts = [];
  for (const category of Object.keys(byCategory).sort()) {
    const rows = byCategory[category];
    const priced = (discount > 0 && category !== 'freight')
      ? rows.map((r) => roundCents(Number(r.amount) * (1 - discount / 100)))
      : rows.map((r) => roundCents(Number(r.amount)));
    const net = sumExact(priced);
    netByCategory[category] = net;
    vatByCategory[category] = roundCents(net * VAT_RATE[category] / 100);
    checksumParts.push(category + '=' + net + '|n=' + rows.length);
  }

  const netTotal = sumExact(Object.values(netByCategory));
  const vatTotal = sumExact(Object.values(vatByCategory));
  console.log(JSON.stringify({
    number: invoice.number || null,
    lineCount: lines.length,
    discountApproved: (discount > DISCOUNT_LIMIT) ? String(flags.approval) : null,
    netByCategory, vatByCategory, netTotal, vatTotal,
    payable: roundCents(netTotal + vatTotal),
    checksum: toBase64(checksumParts.join('|')),
  }, null, 2));
}

main();
```

| Scenario | stdout | exit | Both hosts |
| --- | --- | :---: | :---: |
| two lines, no discount | `netTotal 1259.88`, `vatTotal 50.4`, `payable 1310.28` | 0 | identical |
| 20 % discount with `--approval=alice` | `discountApproved "alice"`, `payable 388.1` | 0 | identical |
| 20 % discount, no approval | — | 4 | identical (`stderr`: *a 20% discount needs an --approval=<who> argument*) |
| category not in the table | — | 3 | identical (`stderr`: *unknown category: licorice*) |

The rounding is the point: `[0.1, 0.2, 0.3]` sums to `0.6000000000000001` by `reduce` on **every** arm
and to `0.6` through `sumExact` on every arm — the difference between a script an auditor can sign off
and a model doing floating point in its head.

Checking the reference script under both hosts:

```bash
# Node arm
echo "$INPUT" | node scripts/invoice_totals.js --approval=alice

# Engine arm: the same file, the same Context lockdown, a plain JDK
mvn -q -pl modules/builder/builder-cli dependency:build-classpath \
    -Dmdep.outputFile=/tmp/cp.txt -Dmdep.includeScope=runtime
java --class-path "$(cat /tmp/cp.txt)" Harness.java "$PWD/scripts/invoice_totals.js"
```

The engine arm needs no GraalVM, only the two artifacts on a classpath. A harness is fifteen lines of
Java if it only mirrors the engine's `Context` builder and base prologue; copy both from
`GraalJsSkillScriptExecutionEngine` rather than reinvent them, or the arm measures the harness. Compare
stdout bytes and exit codes rather than pass/fail heuristics, because the divergences that bite —
completion values, big integers, `Math.sumPrecise` — all show up as different bytes. Spec building:
[`../guides/build-a-spec.md`](../guides/build-a-spec.md).

## When neutrality is the wrong goal

A skill that needs npm packages, a real filesystem, a socket, a subprocess or a timer is not a `.js`
skill script: use the `ProcessSkillScriptExecutionEngine`, Docker or Podman engine Embabel ships, which
spawn a real interpreter and get OS-level containment. The in-JVM engine is hardened, not a security
boundary against a determined guest — POC 26's own limits section says so — and untrusted third-party
scripts belong in a container.

The published `skill-card-generator` skill is the other end of the same judgement: three scripts, plain
ECMAScript, no Node API anywhere in 1 900 lines, and a `discover_assets.js` that hand-rolls `print`,
`joinAbs`, `basename` and a Python-shaped `splitLines` because a shim is cheaper than a portability bug.

## Where this is wired

| Thing | Where |
| --- | --- |
| the engine | `skill/script/GraalJsSkillScriptExecutionEngine` in `modules/skills/skill-scripts-js` — the shared module the builder and the runtime both depend on |
| the Python engine | `skill/graalpy/GraalPySkillScriptExecutionEngine` in `modules/skills/skill-scripts-py` — the same seam for `scripts/*.py`; both products depend on it, and both refuse the `graalpy` choice in a native binary because GraalPy has no native-image support |
| enablement | builder: `builder/skill/script/SkillScriptEngineConfiguration`, `embabel-smith.builder.skill-scripts.enabled`, off by default, with `embabel-smith.builder.skill-scripts.engine` picking `graaljs` (the default) or `graalpy` — one language per builder instance; runtime: `core/ScriptEngineConfig` + `core/AgentSpecSkills`, `embabel-smith.tools.scripts.engine`, unset means `none`, `graaljs` and `graalpy` among the choices |
| installed via | Embabel's `Skills.withScriptExecutionEngine(engine)` |
| call sites | builder: `cli/BuildCommand` → `skill/SkillScriptHost` (build-internal, with-skill eval arm); `cli/SkillRunCommand --skill-dir` → `skill/PublishedSkillHost`. runtime: `core/AgentSpecSkills` and `core/AgentSpecReferences` over a spec's own skill folders, when `embabel-smith.tools.scripts.engine` selects one |
| what the generator is told | `prompts/generate_skill.jinja` — the surface, *"Write plain ECMAScript against that surface: it runs in the reader's own JVM, not in Node and not in a browser"*, and the `{"path": "scripts/<name>.js"}` output contract |
| GraalVM version | root `graalvm.version` (25.6.5.1) manages the `polyglot`/`js`/`python` artifacts for every shipped module, which declare them versionless; the `poc/` reactor pins 25.4.4.1.1 — the pair poc-26 measured — in its own `dependencyManagement` |
| native image | no GraalJS entry in the builder's `native-image/` config; the engine reaches a native image through the traced hints, and a script's own code is never AOT-compiled |
| published tier | `security/AgentSpecSecurityScanner` reports `T3_PARTNER` for a skill that ships JavaScript and `T1_COMMUNITY` for the same skill scriptless |

The tier is a **report**, not a gate: a trust tier is a set of tool-group roles a spec declares, a
script declares none, so no loader consults a tier about a `.js` file, and nothing in the tier machinery
stops or permits the engine — the scanner refuses the dangerous scripts and the sandbox denies the host.
Two gate designs were rejected: a load-time refusal reads a role the script never contributes, and
registering a tool group to give the check a subject would widen the set of exposed roles that
enablement is pinned not to widen. Reasoning in [`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md).

## Evidence

- Every snippet and every table cell here — executed under both hosts on all three arms; 64 probes over
  the language and host surface, one generated plain-script file run unmodified per arm, passing by
  completing rather than by feature-sniffing alone. Measured 2026-11-24 on branch `poc/iteration-3`:
  Zulu OpenJDK 25 (a stock JDK, no GraalVM), Node v26.13.1, GraalJS `25.0.2` and `25.4.4.1.1` resolved
  from the builder's own runtime classpath. The matrix re-measured 2026-12-13 on `poc/iteration-8`,
  after the GraalVM pairing bump: the shipping arm is GraalJS `25.6.5.1` driven through the shipped
  engine itself — fourteen ES2026 conformance probes plus the full surface — Node v26.13.1 re-run
  fresh, and `25.4.4.1.1` re-run as a fidelity check that reproduced its recorded column cell-for-cell;
  the Zulu and GraalVM host JVMs agreed cell-for-cell.
- The engine arm's fidelity — it reproduces `GraalJsSkillScriptExecutionEngine`'s `Context` builder,
  base prologue, module mode for `.mjs` and completion-value-as-exit-code. It ran through that
  reimplementation, not through `SkillRunCommand`; if the two drift, the tree wins.
- The reference script's four scenarios — both arms, diffing stdout and exit code.
- The CLI surface and each denial — `GraalJsSkillScriptExecutionEngineTest`
  (`givesTheScriptACliSurfaceRatherThanANodeOne` asserts `require`, `module` and `__dirname` are
  `undefined`, plus one denial per capability), `SkillScriptToolSurfaceTest`,
  `PublishedSkillScriptToolSurfaceTest`.
- Enablement and wiring — `SkillScriptEngineBeanIT`, `EmbabelSmithBuilderScriptEngineWiringTest`,
  `EvalRunnerScriptArmTest`.
- `skill-card-generator`'s scripts run scriptless-clean — `SkillCardGeneratorScriptsTest`.
- Statements about GraalJS itself — the ES2026 default and its per-version history,
  `--js.ecmascript-version` values, the embedded-`Context` versus `node`-launcher boundary, the embedding
  Maven coordinates, the `js.commonjs-require` option — from
  [the GraalVM JavaScript documentation](https://www.graalvm.org/javascript/docs/).
- The 100 000-iteration statement-budget trip, the 14/14 count, and POC 26's limits —
  [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md),
  [`../../poc/poc-26-graaljs-skill-scripts/README.md`](../../poc/poc-26-graaljs-skill-scripts/README.md).
- These are probes, not the ECMA-262 conformance suite: a feature outside the list is unverified, not
  known-good. They are pinned to these versions, and the ES2026 row moves with the artifact.
- Open gaps — [`../evidence/backlog.md`](../evidence/backlog.md) §Builder — skill scripts.
