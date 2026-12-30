# The skill-first-agent folder

A folder of definitions, seven specs that follow a skill the spec has never seen. Their
progression is carried by named types, because the format has no loop or branch
construct, and no prompt in the folder names a subject matter. Read `NOTES.md` before
changing any step here: it records what the format cannot say, what the platform was
measured to do on replanning, and how the skill name resolves.

## The progression

- `orient/` (`runBriefEstablished`): `UserInput → RunBrief`. Establishes what the task
  asks for and what the working folder offers, before anything is attempted.
- `select/` (`skillChosen`): `RunBrief → SkillDirective`. Activates the skill whose
  description fits the task and records what it asks for. Declares
  `references: [workspace-inventory]`.
- `plan/` (`intentionsPlanned`): `SkillDirective → ActionPlan`. Writes the intentions
  and copies the acceptance criteria the skill itself states, inventing none.
- `act/` (`workPerformed`): `ActionPlan → WorkLog`, with `toolGroups: [file, shell]`.
  Carries out the plan one thing at a time and names every capability it lacked.
- `script/` (`figuresFromScript`): `ActionPlan → ScriptEvidence`. Quotes the figures a
  skill's script printed, or records which of the three ways no script ran. Also
  declares `references: [workspace-inventory]`.
- `verify/` (`taskReported`): two steps. `verifyAgainstCriteria`
  (`ActionPlan + WorkLog + ScriptEvidence → Verification`) judges the run against the
  criteria alone, and `composeTaskReport` (`Verification → TaskReport`) writes the
  report the check supports.
- `escalate/` (`decisionEscalated`): `WorkLog → OpenQuestion`. Names the decision a run
  cannot make for itself, with the evidence gathered for it.

Each definition carries its own `types/` copies of the seam types, because definitions
are specs and a spec declares what it consumes.

## The skill

`skills/workspace-inventory` is the folder's one shipped skill: a script plus its
`SKILL.md`, producing exact figures about a set of files. No step prompt names it and no
production code names it; the `references:` entries in `select/` and `script/` are the
only holders of the name, and `NOTES.md` covers what happens when a new skill is dropped
beside it.

## Running it

`--source folder:agent-specs/skill-first-agent`. The `agents.yml` groups the seven as
one multi-agent specification for the studio; the runtime's folder source does not read it. The
default trust tier refuses this folder before it plans, because `act` declares `shell`;
`--trust-tier high` is the documented way through.

<!-- spec-diagram:start -->

## The specification as a graph

```mermaid
flowchart LR
    agent_skill_first_orient("skill-first-orient")
    step_skill_first_orient_orient("orient")
    agent_skill_first_select("skill-first-select")
    step_skill_first_select_select("select")
    agent_skill_first_plan("skill-first-plan")
    step_skill_first_plan_plan("plan")
    agent_skill_first_act("skill-first-act")
    step_skill_first_act_act("act")
    agent_skill_first_script("skill-first-script")
    step_skill_first_script_script("script")
    agent_skill_first_verify("skill-first-verify")
    step_skill_first_verify_composeTaskReport("composeTaskReport")
    step_skill_first_verify_verifyAgainstCriteria("verifyAgainstCriteria")
    agent_skill_first_escalate("skill-first-escalate")
    step_skill_first_escalate_escalate("escalate")
    type_RunBrief("RunBrief")
    entry_UserInput("UserInput")
    type_SkillDirective("SkillDirective")
    type_ActionPlan("ActionPlan")
    type_WorkLog("WorkLog")
    type_ScriptEvidence("ScriptEvidence")
    type_TaskReport("TaskReport")
    type_Verification("Verification")
    type_OpenQuestion("OpenQuestion")
    skill_workspace_inventory("workspace-inventory")
    goal_runBriefEstablished("runBriefEstablished")
    goal_skillChosen("skillChosen")
    goal_intentionsPlanned("intentionsPlanned")
    goal_workPerformed("workPerformed")
    goal_figuresFromScript("figuresFromScript")
    goal_taskReported("taskReported")
    goal_decisionEscalated("decisionEscalated")
    agent_skill_first_orient -.-> step_skill_first_orient_orient
    agent_skill_first_select -.-> step_skill_first_select_select
    agent_skill_first_plan -.-> step_skill_first_plan_plan
    agent_skill_first_act -.-> step_skill_first_act_act
    agent_skill_first_script -.-> step_skill_first_script_script
    agent_skill_first_verify -.-> step_skill_first_verify_composeTaskReport
    agent_skill_first_verify -.-> step_skill_first_verify_verifyAgainstCriteria
    agent_skill_first_escalate -.-> step_skill_first_escalate_escalate
    step_skill_first_orient_orient --> type_RunBrief
    type_RunBrief --> step_skill_first_select_select
    entry_UserInput --> step_skill_first_orient_orient
    step_skill_first_select_select --> type_SkillDirective
    type_SkillDirective --> step_skill_first_plan_plan
    step_skill_first_plan_plan --> type_ActionPlan
    type_ActionPlan --> step_skill_first_act_act
    type_ActionPlan --> step_skill_first_script_script
    type_ActionPlan --> step_skill_first_verify_verifyAgainstCriteria
    step_skill_first_act_act --> type_WorkLog
    type_WorkLog --> step_skill_first_verify_verifyAgainstCriteria
    type_WorkLog --> step_skill_first_escalate_escalate
    step_skill_first_script_script --> type_ScriptEvidence
    type_ScriptEvidence --> step_skill_first_verify_verifyAgainstCriteria
    step_skill_first_verify_composeTaskReport --> type_TaskReport
    step_skill_first_verify_verifyAgainstCriteria --> type_Verification
    type_Verification --> step_skill_first_verify_composeTaskReport
    step_skill_first_escalate_escalate --> type_OpenQuestion
    skill_workspace_inventory -.-> step_skill_first_select_select
    skill_workspace_inventory -.-> step_skill_first_script_script
    type_RunBrief --> goal_runBriefEstablished
    type_SkillDirective --> goal_skillChosen
    type_ActionPlan --> goal_intentionsPlanned
    type_WorkLog --> goal_workPerformed
    type_ScriptEvidence --> goal_figuresFromScript
    type_TaskReport --> goal_taskReported
    type_OpenQuestion --> goal_decisionEscalated
    classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    class agent_skill_first_orient,agent_skill_first_select,agent_skill_first_plan,agent_skill_first_act,agent_skill_first_script,agent_skill_first_verify,agent_skill_first_escalate agent
    class step_skill_first_orient_orient,step_skill_first_select_select,step_skill_first_plan_plan,step_skill_first_act_act,step_skill_first_script_script,step_skill_first_verify_composeTaskReport,step_skill_first_verify_verifyAgainstCriteria,step_skill_first_escalate_escalate step
    class type_RunBrief,type_SkillDirective,type_ActionPlan,type_WorkLog,type_ScriptEvidence,type_TaskReport,type_Verification,type_OpenQuestion type
    class entry_UserInput entry
    class skill_workspace_inventory skill
    class goal_runBriefEstablished,goal_skillChosen,goal_intentionsPlanned,goal_workPerformed,goal_figuresFromScript,goal_taskReported,goal_decisionEscalated goal
    linkStyle 0 stroke:#b493ff
    linkStyle 1 stroke:#b493ff
    linkStyle 2 stroke:#b493ff
    linkStyle 3 stroke:#b493ff
    linkStyle 4 stroke:#b493ff
    linkStyle 5 stroke:#b493ff
    linkStyle 6 stroke:#b493ff
    linkStyle 7 stroke:#b493ff
    linkStyle 8 stroke:#ffb066
    linkStyle 9 stroke:#ffb066
    linkStyle 10 stroke:#ffb066
    linkStyle 11 stroke:#ffb066
    linkStyle 12 stroke:#ffb066
    linkStyle 13 stroke:#ffb066
    linkStyle 14 stroke:#ffb066
    linkStyle 15 stroke:#ffb066
    linkStyle 16 stroke:#ffb066
    linkStyle 17 stroke:#ffb066
    linkStyle 18 stroke:#ffb066
    linkStyle 19 stroke:#ffb066
    linkStyle 20 stroke:#ffb066
    linkStyle 21 stroke:#ffb066
    linkStyle 22 stroke:#ffb066
    linkStyle 23 stroke:#ffb066
    linkStyle 24 stroke:#ffb066
    linkStyle 25 stroke:#ffb066
    linkStyle 26 stroke:#5fe3a1
    linkStyle 27 stroke:#5fe3a1
    linkStyle 28 stroke:#ffb066
    linkStyle 29 stroke:#ffb066
    linkStyle 30 stroke:#ffb066
    linkStyle 31 stroke:#ffb066
    linkStyle 32 stroke:#ffb066
    linkStyle 33 stroke:#ffb066
    linkStyle 34 stroke:#ffb066
```

<!-- spec-diagram:end -->
