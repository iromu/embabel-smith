# P7 Result: Firing Scope — Once Per Run or Once Per Step?

## Question

Do rails fire once per run or once per step? Does each step in a multi-step plan trigger validation, or only the final delivered result?

## Test

Planned as: run a multi-step pack; log every validation against the delivered output.

**Done instead as platform API analysis** — the pinned 1.5.6 jar's `ToolLoopLlmOperations.doTransform` was read (as recorded on the research page) to establish where validation runs relative to the tool loop. The multi-step pack was not run; run-based verification was not performed.

## Result

**Rails fire once per run, on the final result only — settled by platform API analysis, not by a run.**

Evidence from the research page (§3, "The seams"):

1. "The assistant rail fires after the tool loop, on the final result only."
2. "In `ToolLoopLlmOperations.doTransform`, `validateUserInput` runs before `ToolLoop.execute`, and `validateAssistantResponse` runs after `ToolLoopResult.getResult()`. Intermediate tool-calling iterations are not validated."

The platform's execution model:
- `validateUserInput` fires before the tool loop starts
- `validateAssistantResponse` fires after the tool loop completes, on the final result
- Intermediate tool-calling iterations are not validated

This means:
- Reply guardrails fire once per run (on the final delivered result)
- They do not fire per step in a multi-step plan
- They fire "before delivery" as the research page states

## Decision Settled

**E (firing scope)**: **Settled.** Rails fire once per run, on the final result only. Intermediate steps are not validated.

**Status**: Settled by platform API analysis; run-based verification not performed.
