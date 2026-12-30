# 6. Security evaluation happens before publication

## Status

Accepted.

## Context

A spec source is writable by anything that can generate or refine a spec — the builder itself, the
improvement loop, hand authorship — and a published spec is executable by every surface that reads
the source. The alternative is trusting at run time only: whatever lands in a source runs, and the
bad spec is caught (or not) by the trust tier at execution. The literature number behind the choice:
26.1% of community specs carry vulnerabilities
([`research/04`](../research/04-poc-run-results.md) shared results, §7.3).
[`engineering_principles.md`](../architecture/engineering_principles.md) §3 puts it as a builder
duty — validation before publication, and "evaluation must happen before an agent package is
trusted or published".

## Decision

Evaluation gates the write, in a fixed order
([`builder.md`](../architecture/builder.md) §Pipeline):

1. **Validate before write is mandatory.** The deterministic `AgentSpecValidator` must pass the
   draft; an invalid draft returns a blocked result and nothing is written.
2. **The order is validate → write → evaluate, then publish.** The eval invoker deploys the spec and
   runs the goal it declares — the runtime's own path — before anything is published.
3. **The skill target is gated differently:** a with-skill versus no-skill eval lift rather than an
   absolute score, with the `inspect` gate run before any eval call is paid for.
4. **An install-time static scan audits what the spec declares** — prompt injection in the spec's own
   prompt and secret exfiltration at `CRITICAL`, network references, high-privilege tool groups and
   untrusted-input→shell chains at `WARN` — producing `SAFE`/`REVIEW`/`BLOCK` and a minimum trust
   tier ([`research/04`](../research/04-poc-run-results.md) §7.3).
5. A run then executes under the **trust tier**, which is the enforcement side of the same contract:
   a tier is a set of tool-group role names, checked per spec before execution
   ([`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md)).

## Consequences

- Nothing unvalidated or unevaluated reaches a source through the builder's path; a build below the
  score gate after the refinement bound reports and stops, publishing nothing.
- The scan's tier mapping agrees with the runtime policy — its "load at T3+" is exactly what the
  runtime's tiers admit ([`research/04`](../research/04-poc-run-results.md) §7.3).
- The scan audits **declared** content only: a novel rephrasing outside its pattern set can slip
  through, and a capability smuggled through a bundled script is beyond a static YAML scan. It is a
  complement to sandboxing and dependency auditing, not a replacement
  ([`builder.md`](../architecture/builder.md) §Security scan and lifecycle).
- The gates cost model calls: the eval deploy is a paid run per build, and every `agent-spec` build
  also generates and scores a multi-agent specification candidate — a second set of model calls per build.
- Lifecycle state is the post-publication counterpart: a retired spec is blocked from running even
  where its tier would admit it
  ([`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) §Lifecycle state).

## Sources

[`builder.md`](../architecture/builder.md) §Pipeline, §Evaluation and refinement, §Security scan and
lifecycle; [`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md);
[`research/04`](../research/04-poc-run-results.md) §7.3 (claims C12/C18, POCs 10 and 21);
[`engineering_principles.md`](../architecture/engineering_principles.md) §3.
