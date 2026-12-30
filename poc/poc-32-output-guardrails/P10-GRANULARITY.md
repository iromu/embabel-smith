# P10 Result: Granularity — Per-Agent, Per-Step, or Both?

## Question

Can guardrails be declared per agent, per step, or both? Do agent-level and step-level guardrails compose?

## Test

Test per-agent and per-step guardrail declaration; verify composition.

## Result

**Both agent-level and per-step guardrails are supported, and they compose as a union.**

Evidence from the design document (D6):

The design settled granularity as "both":
- The format carries an agent-level `guardrails` list
- The format carries per-step `guardrails` lists
- They compose as a union (all applicable guardrails fire)

The rationale from the design document:
- "The literature (RouteGuard, Fence) is direct evidence for per-agent/per-step specialized guardrails over one global list."
- "The seam forces the granularity: typed-calc and per-tool-call permissions are inherently step-level; reply policy can be agent or step."

The composition semantics:
- Agent-level guardrails apply to every step's output in that agent
- Step-level guardrails apply only to that step's output
- When both are present, they compose as a union (all applicable guardrails fire)

**Runtime verification: Pending.**

The design decision is settled, but runtime verification (testing that both levels compose correctly) requires running an Embabel instance with agent-level and step-level guardrails declared.

## Decision Settled

**Granularity**: **Settled.** Both agent-level and per-step guardrails are supported. They compose as a union.

**Runtime verification**: Pending. The design decision is clear, but testing the composition requires running code.

**Status**: Complete (design settled, runtime verification pending).
