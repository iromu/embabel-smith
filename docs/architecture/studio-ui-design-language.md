# Studio UI design language

One palette and one button taxonomy behind the studio frontend (`modules/studio/frontend`). The tokens
live in `assets/tokens.css`, the button and icon classes in `assets/shell.css`; every value below is
quoted from those two sheets. The shell itself is described in [`studio.md`](studio.md).

## The palette

Surfaces are a deep-space navy/violet ramp, one step darker than the app's page background so the
canvas reads as a workspace rather than a page. The page background comes from `$dark-page`
(`--app-bg → --q-dark-page`); the two scales are exposed side by side, not aliased.

| Token | Value | Role |
| --- | --- | --- |
| `--p-bg` … `--p-surface-4` | `#0a0e21` … `#273259` | the canvas surface ramp |
| `--p-line` / `-2` / `-3` | white at `0.075` / `0.12` / `0.2` | hairline, visible, strong borders |
| `--p-ink` … `--p-ink-4` | `#e8edf6` … `#4d5a70` | text and icons, brightest to faintest |
| `--p-accent` (+`-soft`) | `#38BDF8` | actionable and selected |
| `--p-go` (+`-soft`) | `#2fd08a` | the primary action |
| `--p-warn` | `#f5a524` | warning |
| `--p-hot` (+`-soft`) | `#ff5d73` | dismiss and destructive |

Two more ramps: node kinds (`--k-agent` … `--k-entry`) and port types (`--t-model` … `--t-any`) — the
identity colour a node wears in the graph and the inspector, shared with edges, dots and legends.
Elevation is four shadows (`--e-1` … `--e-pop`), each card carrying a hairline inner highlight.
Motion is one duration and one easing (`--dur: 160ms`, `--ease: cubic-bezier(0.2, 0.7, 0.3, 1)`),
collapsed to `1ms` under `prefers-reduced-motion`.

## The button taxonomy

Colour signals the role; a button's class carries its look. Five roles, one class each:

| Role | Class | Look |
| --- | --- | --- |
| Primary action | `.cbtn--go`; `q-btn color="positive"` in panes and dialogs | green gradient, dark text, glow shadow — every pane's main action (Run, Build, Generate, Publish, Evaluate, Scan, Import, Save); the canvas Run keeps the native `.cbtn--go` |
| Actionable / selected | `.cbtn--accent`, `[data-on="1"]`, `.hbtn--on` | `--p-accent` text on a soft-accent background (`--p-accent-soft`, alpha 0.16) |
| Dismiss / destructive | `q-btn color="negative"`; the removable-chip × | `--p-hot` via Quasar — every close and cancel. The `.chipset__c` × wears a muted `--p-hot` at rest (`color-mix(--p-hot 65%, --p-ink-3)`) and the full hue on hover, so a delete affordance reads as dismiss even before the pointer lands on it |
| Utility | `.cbtn`, `.cbtn--sq` | neutral `--p-ink-2`, faint hover; `--sq` is the icon-only square. Panes use these too — Quasar `outline` is retired |
| Disabled | `:disabled` on any of the above | `opacity: 0.35; cursor: not-allowed` |

Icon buttons (`.hbtn` in the header, `.rail__b` on the rail, `.studio-rail__b` on a pane's rail foot)
are borderless and transparent by default, `--p-ink-3` when idle, `--p-ink` on hover, `--p-accent`
with a soft-accent background when active. The rail's active entry additionally gets the glowing
indicator bar. Segmented controls (`.seg__b`) light the chosen button and keep the rest quiet;
`.cbtn--go[disabled]` is the one exception to the disabled rule — `cursor: progress`, because a run
in flight is the thing being blocked, not a dead control.

## Surfaces, fields and labels

Every floating surface — shell panels, canvas floats, pane panels (`.pane-float`) — mounts one
recipe: `--float-bg` (a translucent `--p-surface`) with `--float-blur` (`blur(18px) saturate(1.15)`).
Dialogs carry `--e-3` and sit above popovers, which carry `--e-pop`; menus, tooltips and
notifications have one retune each in `global.css`, portal-safe. Form fields are retuned in all
three variants (filled, outlined, standard): `--p-line-2` ring, `--p-accent` focus, ink-ramp label.
Sliders have one track value — `rgba(255, 255, 255, 0.09)` in `shell.css`; the components'
`track-color` props are deleted, so no canvas can override the house track with an inline style.
The section label is `.eyebrow` (10.5px/600/0.7px/uppercase/`--p-ink-3`) everywhere, including
`.section-label`. Filled badges carry a deep-space label (`#04240f` on go, `#0a0e21` on hot/negative)
— never white or black. Numeric columns use `.num`/`.tabular`; identifiers use `var(--mono)`.

## Where each pattern lands

- **Close and dismiss** is always `<q-btn flat dense round icon="close" color="negative" />` —
  panel chrome (App, PaneSurface, FlowInspector, RunQueuePopover), dialogs (WelcomeScreen,
  ImportPreviewDialog), and editors (SkillFileEditor). No sheet defines a custom close class; the
  old `.ib` pills are gone from those surfaces.
- **The command bar** (canvas bottom) orders the taxonomy left to right: Run (`.cbtn--go`), then
  the accent actions (Queue, Simplified), then neutral squares (cancel, zoom, fit).
- **The header and rail** use only the icon-button classes — no borders, no pills, no grey;
  a disabled header button hands its tooltip to the slot around it, because a disabled button
  never fires hover.

## Evidence

- `modules/studio/frontend/src/assets/tokens.css` — every palette, elevation and motion value; the
  float recipe (`--float-bg`, `--float-blur`) and `--brand-spectrum`.
- `modules/studio/frontend/src/assets/shell.css` — `.hbtn`, `.rail__b`, `.studio-rail__b`,
  `.cbtn` and its variants, `.seg__b`, `.pane-float`; the disabled rules and the `:not(:disabled)`
  hover guards.
- `modules/studio/frontend/src/assets/global.css` — the portal-safe popup retunes, the filled
  `.q-btn.bg-positive` green, the dark-label badge rule, `.section-label` on the eyebrow language.
- `modules/studio/frontend/src/components/` and `src/panes/` — the `q-btn color="negative"` close
  buttons, the `color="positive"` CTAs, `.cbtn` utilities, `.chipset` chips.
