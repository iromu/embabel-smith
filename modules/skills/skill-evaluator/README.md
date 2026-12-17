# skill-evaluator

The Tier 1 static skill validator. `Tier1Runner` runs a static pipeline over a skill folder or a
folder of skills and answers one `ValidationResult` per validator. There is no model call and
nothing is executed: SnakeYAML and Jackson are the only runtime dependencies. The module is a
port of a Python `tier1` pipeline — the `NOTICE` names the upstream (NVIDIA SkillEvaluator,
Apache-2.0).

It is a library, not a gate: the pipeline reports findings and severities, and the consumer
decides what blocks.

## The pipeline

The default lineup (`Tier1Runner.DEFAULT_CHECKS`) runs nine named checks in this order:

| Check | Validator result names | What it reads |
| --- | --- | --- |
| `schema` | Schema & Repository Governance | `SKILL.md` frontmatter, body sections, tree layout |
| `version` | Semantic Version Validation | strict `x.y.z` labels and a strict bump against `previousVersion` |
| `security` | Security Scan | the SkillSpector CLI, through the `SecurityScanner` SPI |
| `pii` | PII Scan | personal data and local identifiers in scannable files |
| `license` | License Compliance | license files and SPDX headers |
| `code-integrity` | Code Risk Analysis, Secrets Detection, Code Integrity & Hygiene | Bandit and packaged Semgrep rules; the Gitleaks secrets scan; banned packages |
| `unicode` | Unicode Smuggling Detection | zero-width and bidi characters in text files |
| `quality` | Quality Score (4-Dimension Analysis) | a 0-100 score, failing below the floor (default 70, `Constants.QUALITY_DEFAULT_MIN_SCORE`) |
| `lint` | Script Lint (Advisory) | scripts parsed by a small Python syntax model (`PythonSyntax`) for functions, nesting and magic numbers |

The target is one skill folder (it carries a `SKILL.md`) or a root folder: the validators locate
every skill directory under the root (`ScanPaths.findAllSkills`) and validate each. Options come
from `Tier1Runner.builder()` — `checks`, `skip` (`secrets` alone skips only the Gitleaks scan),
`minScore`, `previousVersion`, `failFast`, `continueOnFailure`, and `SecretsScanner` /
`SecurityScanner` overrides for the two binary-backed checks. An unrecognised check name is
reported as an error result, never ignored.

## The consumer

The builder's skill target. `skill/SkillInspector` in `builder-common` is the only production class
outside this module that imports `org.iromu.embabel.smith.skill.evaluator`; it materialises a
generated draft as `SKILL.md` in a temp folder and runs the binary-free subset — `schema`,
`version`, `quality`, `unicode`, `lint`, `license`, `pii`. The binary-backed checks (`security`,
`secrets`, `code-integrity`) run only on an explicit full-inspection request, because a missing
third-party binary would otherwise decide whether a build succeeds.

The blocking/advisory split lives in the inspector, not here: `pii` is advisory by check name,
and every other failing check blocks — so the default lineup leaves six blocking checks. What a
blocked finding costs (a redraft request back to the model, up to `--max-inspect` times) and the
full gate description:
[`docs/architecture/builder.md`](../../../docs/architecture/builder.md) §skill.

## What this is not

- Not a linter that runs anything: script lint parses, it does not execute, and no part of the
  module invokes a model or a skill's code.
- Not a verdict: findings, severities and gate failures are reported; the classification into
  what blocks a build belongs to the consumer.
- Not dependent on its third-party tools: Gitleaks, SkillSpector, Bandit and Semgrep are absent
  by default, and an absent binary is recorded as an incomplete scan, never as a pass.

## Where the detail lives

- Module map: [`docs/architecture/modules.md`](../../../docs/architecture/modules.md) §Module map.
- The builder's gate around this pipeline, including which checks block:
  [`docs/architecture/builder.md`](../../../docs/architecture/builder.md) §skill.
- The thresholds behind the schema, quality and lint findings: `util/Constants.java`.
- An ArchUnit test pins the layering: `model`, `spi` and `util` never depend on `validator`.
