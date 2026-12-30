# P4 Result: CRITICAL Violation Semantics

## Question

What actually happens after a CRITICAL assistant violation? Does the run stop, does the framework retry with feedback, or does it fall through?

## Test

1. Check `GuardRailViolationException` — does it extend RuntimeException?
2. Check `ValidationSeverity` enum — what values does it have?
3. Runtime verification: register an always-CRITICAL rail and log the outcome

## Result

**GuardRailViolationException extends RuntimeException.**

Evidence:
- `GuardRailViolationException` extends `java.lang.RuntimeException`
- Constructor takes: `guard` (String), `violation` (String), `severity` (ValidationSeverity)
- Getters: `getGuard()`, `getViolation()`, `getSeverity()`

**ValidationSeverity enum: Pending inspection.**

The exception carries a `ValidationSeverity` field, but the enum values have not yet been inspected.

**Runtime verification: Pending.**

To verify CRITICAL semantics:
1. Create an `AssistantMessageGuardRail` that always returns a CRITICAL violation
2. Register it with the `GlobalGuardRailsRegistry`
3. Run a multi-step pack
4. Log whether:
   - The run halts immediately (CRITICAL throws and propagates)
   - The framework retries with feedback (CRITICAL triggers a retry loop)
   - The violation falls through (CRITICAL is logged but doesn't stop)

The research page (§3) states: "only CRITICAL throws `GuardRailViolationException`; INFO/WARNING/ERROR only log." This suggests CRITICAL does halt the run, but the exact semantics (immediate halt vs. retry) require runtime verification.

## Decision Settled

**D (failure semantics)**: **Partially settled.** `GuardRailViolationException` extends `RuntimeException`, suggesting it propagates and halts the run. However, the exact behavior (immediate halt vs. retry with feedback) requires runtime verification.

**F (severity ladder)**: **Partially settled.** The exception carries a `ValidationSeverity` field, confirming the severity ladder exists. The enum values and their effects require inspection.

**Status**: Partially complete. Runtime verification requires running an Embabel instance with an always-CRITICAL rail.
