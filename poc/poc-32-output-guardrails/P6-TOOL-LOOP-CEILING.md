# P6 Result: Tool-Loop Ceiling Property

## Question

Is the tool-loop ceiling property (`embabel.agent.platform.toolloop.max-iterations`) live on 1.5.6?

## Test

1. Check the `RunPosture` class comment (lines 157-162): "TOOL_LOOP_CEILING_PROPERTY has no reader on 1.5.4"
2. Decompile `ToolLoopConfiguration` from `embabel-agent-api-1.5.6.jar`
3. Check for `@ConfigurationProperties` annotation and field binding

## Result

**The property IS live on 1.5.6.**

Evidence:
- `ToolLoopConfiguration` is annotated with `@ConfigurationProperties(value="embabel.agent.platform.toolloop")`
- The class has a field `maxIterations` (int)
- Spring Boot binds `embabel.agent.platform.toolloop.max-iterations` to this field
- The constructor calls `requirePositiveIterationCap(maxIterations, "embabel.agent.platform.toolloop.max-iterations")` which validates the value is positive

The `RunPosture` comment about the property being inert is outdated (written for 1.5.4). On 1.5.6, the property is bound via `@ConfigurationProperties` and reaches the `ToolLoopConfiguration` bean.

## Decision Settled

**J (hard transaction limit)**: The tool-loop ceiling property is live on 1.5.6. A run stopped by the ceiling arrives as a named bound (the property value), not just as an effect.

**Status**: Complete.
