# P1 Result: Prescription Source

## Question

How does the runtime-wired alignment checker resolve the prescribed skill/knowledge text from
the run's pack, and are the on-disk documents (SKILL.md, references) pinned against post-run
edits — via (a) a re-read pinned to the pack `contentHash`, or (b) a static registry keyed by
the pack hash?

## Test bed

The real `agent-specs/skill-first-agent/` composite (seven definitions, one shared
`skills/workspace-inventory` skill at the source root), resolved through
`FolderSpecSource`, hashed through `PackContentHasher`, and loaded through the platform's
`Skills`/`LoadedSkill`. Probe: `PrescriptionSourceProbeTest`, four tests, all green
(`./mvnw -Ppoc -pl poc/poc-33-skill-alignment-probe test`). Prototype:
`SkillPrescriptionRegistry`.

## Findings

1. **The pack `contentHash` covers the YAML surface only.** The hasher's allowlist is
   `manifest.yml`, `goal.yml`, `a2ui.yml`, `tool-groups.yml`, `mcp.json`, and the `steps/`
   and `types/` YAML — and the skill documents live outside every pack root entirely (the
   shared `skills/` folder sits at the source root, above the definition directories).
   Measured: appending a line to `SKILL.md` leaves the resolved pack hash byte-identical;
   the control edit (a line appended to `steps/select.yml`) moves it.

2. **The platform carries the prescription text at load time.** `LoadedSkill.getInstructions()`
   returns the SKILL.md body on the loaded skill (asserted: it contains the shipped
   prescription phrase), and `getBasePath()` is the skill folder. No disk read is needed to
   snapshot what a run is offered.

3. **The activation serves the loaded text, not the live disk.** `Skills.activate(...)`
   returns byte-identical text before and after a post-load edit of `SKILL.md`. A run
   following this load sees the ingest-time text, so an ingest-time snapshot is exactly what
   the run followed — the pin is honest, not approximate.

4. **The registry pattern works and degrades honestly.** `SkillPrescriptionRegistry.snapshot`
   keyed each pack's skill documents by pack name and ingest-time hash (own `skills/` first,
   parent's shared one second, mirroring `PackSkills`). Measured: a post-run `SKILL.md` edit
   does not move what the registry answers; a lookup under a drifted (recomputed) hash misses
   — the checker degrades to no verdict rather than a wrong one. Sibling definitions reach the
   same shared skill under their own pack hashes.

## Decision settled

**(b) the ingest-time registry.** Option (a), a contentHash-pinned re-read, is infeasible as
the format stands: the hash never covers the documents it would need to pin, and extending
the allowlist would move every existing hash (drift detection, lifecycle baselines) — a format
change with compatibility costs this change does not carry. The registry is self-contained in
the runtime: `RuntimeCore` already walks the skill folders at ingest (`PackSkills`), so the
snapshot rides an existing seam.

**Residual window, named:** the platform's `readResource` tools may read reference files from
disk at invocation time, so a reference file edited between ingest and the run's read is not
pinned by the registry. The check's evidence base — the activated skill's instructions and the
script evidence — is served from loaded metadata and is pinned.

Design D4 revised accordingly: the leaning ("contentHash-pinned re-read, registry fallback")
becomes the registry, full stop.
