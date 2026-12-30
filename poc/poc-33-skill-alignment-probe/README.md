# POC 33: Skill/Knowledge Alignment Probe

## Purpose

Settle the open points of the `skill-knowledge-alignment-guardrail` change before production
implementation, against the real `agent-specs/skill-first-agent/` pack and the pinned 1.5.6
jars. Two probes:

| Probe | Question | Settles | Status |
|-------|----------|---------|--------|
| P1 | Where does the runtime-wired checker resolve the prescribed skill text from, and how is it pinned against post-run edits? | Design D4 (prescription source) | **Settled** — ingest-time registry keyed by the pack hash; see P1-PRESCRIPTION-SOURCE.md |
| P2 | Does an alignment check produce CRITICAL for a figure absent from script evidence, and what does the landed post-run seam do with it? | The CRITICAL/WARNING claims split and the re-run question (design Q4) | **Settled** — the split validates against real prescription text; the live run's hard claims were evidence-backed and the check stayed silent; no bounded re-run — see P2-CRITICAL-PROBE.md |

## Test Bed

- `agent-specs/skill-first-agent/` — the composite pack: seven definitions, the shared
  `skills/workspace-inventory` skill (SKILL.md + `scripts/inventory.py`), typed outputs
  `SkillDirective`, `ActionPlan`, `ScriptEvidence`, `Verification`, `TaskReport`.
- `poc-support` — the frozen copies the POCs consume: `FolderSpecSource`, `PackContentHasher`,
  `RuntimeCore` (pre-guardrails), `PackSkills`, `ScriptEngineConfig`.
- Platform 1.5.6: `Skills`/`LoadedSkill`, `Blackboard`, `GuardRailViolationException`,
  `ValidationSeverity`.

## Verification

Each probe is a test under `src/test` (deterministic; no endpoint needed for P1 or P2's
deterministic leg), run with:

```bash
./mvnw -Ppoc -pl poc/poc-33-skill-alignment-probe test
```

P2's live leg adds the endpoint-gated `LivePackRunProbeIT`, run with the `live` profile and
the thinking model — `instruct` fails the post-tool-loop JSON binding on this
pipeline:

```bash
EMBABEL_MODELS_DEFAULT_LLM=thinking \
  ./mvnw -Ppoc,live -pl poc/poc-33-skill-alignment-probe verify
```

Results are recorded in this README and the per-probe result files.

## Results

P1 is settled: the prescription source is an **ingest-time registry keyed by the pack name and
the ingest-time `contentHash`**. The contentHash-pinned re-read alternative is infeasible —
the hasher's allowlist covers the pack's YAML surface only, so a SKILL.md edit leaves the hash
untouched — and the platform serves the activated skill's text from loaded metadata, so the
snapshot is exactly what a run following the ingest sees. Details in
[P1-PRESCRIPTION-SOURCE.md](P1-PRESCRIPTION-SOURCE.md); design D4 revised accordingly.

P2 is settled: the CRITICAL/WARNING split validates against real prescription text — an
improvised figure and a false-compliance claim produce CRITICAL and fail the run at the
landed seam, soft signals warn without halting, and a compliant quote passes. The live leg
ran the real pack end to end (thinking; instruct fails the post-tool-loop JSON
binding) and the check was honestly silent: the delivered output's hard claims were all
carried by `ScriptEvidence`, and the blackboard shape poc-32 left pending is recorded —
step outputs bind as `LinkedHashMap` under their decapitalized short names. Q4: a bounded
re-run with the violation as feedback is **not** worth building in this change. Details in
[P2-CRITICAL-PROBE.md](P2-CRITICAL-PROBE.md).
