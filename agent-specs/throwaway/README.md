# The throwaway skill folder

Not a spec: no manifest at its top level, so a folder source over this directory
resolves zero specs and the catalog's own folder source passes it by without a word. It
is one skill, `release-notes`, with the two companions a skill carries when its workflow
needs figures and rules:

- `skills/release-notes/SKILL.md`: the workflow. Settle the set of changed files, read
  the severity rules, run the script over the files and quote its figures, label each
  file from the rules, and write one bullet per group, most severe first.
- `skills/release-notes/scripts/changes.py`: computes the per-file figures, the totals
  by file kind and the digest over the whole set. The script, not the run, is the source
  of every number in the notes.
- `skills/release-notes/references/severity-rules.md`: the only severity labels a bullet
  may carry, and the tie-breaks the labels need.

## What it is for

It is the shape you drop into a running source to hand it a capability it has never
seen. A definition that names the skill in its `references:` picks it up with no edit
to the spec, provided the folder lands where the source's skill containers cover it;
`../skill-first-agent/NOTES.md` records the measurement of exactly that move, with a
skill the spec had never seen.

The skill also shows the host-dependent half of a skill: the script runs only where the
host has script execution switched on, and the workflow says what to do instead where
it does not.
