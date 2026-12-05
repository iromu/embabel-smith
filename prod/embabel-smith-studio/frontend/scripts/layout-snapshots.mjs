// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
//
// Geometry snapshot regression for the studio shell.
//
// jsdom cannot take a geometry snapshot (getBoundingClientRect returns zeros there), and a screenshot
// diff would fail on font rendering, sub-pixel text and the graph's own node positions. What is
// worth pinning is the chrome's boxes: the header, the status bar, the rail and its buttons, the
// panel, the canvas surface and the HUD that floats over it. Those are sized by CSS rules, so a
// change to a rule moves a number here and names the selector that moved.
//
// Baselines live in __baseline__/<viewport>/<route>.json as { selector: [x, y, w, h] } — boxes
// rounded to whole pixels, viewport-relative. `--update` rewrites them (that is how a deliberate
// layout change is landed); without it the script compares and exits non-zero on any delta, listing
// per-selector deltas rather than a single pass/fail.
//
// Read-only against the dev server: nothing here starts, restarts or kills it.

import { mkdirSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { BASE, ROUTES, captureBoxes, evalIn, launchChrome, measureRoute, openPage, probeBase, probeTarget } from './layout-harness.mjs'

const HERE = dirname(fileURLToPath(import.meta.url))
const BASELINE_DIR = join(HERE, '__baseline__')

const VIEWPORTS = [
  { id: '1440x900', w: 1440, h: 900 },
  { id: '1280x800', w: 1280, h: 800 },
  { id: '2560x1440', w: 2560, h: 1440 },
  { id: '768x1024', w: 768, h: 1024 },
  { id: '390x844', w: 390, h: 844 },
]

// Chrome the shell owns on every route. Kept to boxes a stylesheet sets: a box whose width comes
// from a word (a crumb, a hint line) would pin the wording as well as the layout.
const COMMON = [
  { name: 'header', sel: '.shell__head' },
  { name: 'statusBar', sel: '.shell__foot' },
  { name: 'brand', sel: '.brand' },
  { name: 'viewSwitch', sel: '.seg' },
  { name: 'fileTools', sel: '.filetools' },
  { name: 'runQueueButton', sel: 'button[aria-label="Run queue"]' },
]

// The canvas view's own surfaces: the rail, its buttons (each instance), the sliding panel, the
// canvas surface and the four pieces of HUD chrome that float on it.
const CANVAS = [
  { name: 'rail', sel: '.rail' },
  { name: 'railButtons', sel: '.rail__b', all: true, limit: 8 },
  { name: 'panel', sel: '.panel' },
  { name: 'panelHead', sel: '.panel__h' },
  { name: 'canvasSurface', sel: '.canvas-wrap' },
  { name: 'hudTools', sel: '.float--tools' },
  { name: 'hudBar', sel: '.float--bar' },
  { name: 'hudLegend', sel: '.float--legend' },
  { name: 'hudMini', sel: '.float--mini' },
]

// A pane route: the floating surface the pane renders inside, and the stack it scrolls.
const PANE = [
  { name: 'paneSurface', sel: '.psurface' },
  { name: 'paneSurfaceHead', sel: '.psurface__h' },
  { name: 'paneSurfaceBody', sel: '.psurface__b' },
  { name: 'paneStack', sel: '.pane-stack' },
]

const selectorsFor = (route) => [...COMMON, ...(route.canvas !== null ? CANVAS : PANE)]
const slug = (path) => (path === '/' ? 'root' : path.replace(/^\//, ''))
const baselinePath = (vpId, path) => join(BASELINE_DIR, vpId, `${slug(path)}.json`)

async function main() {
  const update = process.argv.includes('--update')
  const blocked = probeBase() ?? (await probeTarget())
  if (blocked) {
    console.log(`skipped: ${blocked}`)
    return 2
  }

  console.log(`geometry snapshots (${update ? 'update' : 'compare'}) at ${VIEWPORTS.length} windows against ${BASE}`)
  const chrome = await launchChrome('layout-snapshots')
  let cdp
  let deltas = 0
  let missing = 0
  let same = 0
  try {
    cdp = await openPage(chrome)
    for (const vp of VIEWPORTS) {
      for (const route of ROUTES) {
        // shrink: 0 — the snapshot is the static box; the resize behaviour is the contract's check.
        await measureRoute(cdp, route, vp, { shrink: 0 })
        const boxes = await evalBoxes(cdp, route)
        const file = baselinePath(vp.id, route.path)
        if (update || !existsSync(file)) {
          mkdirSync(dirname(file), { recursive: true })
          writeFileSync(file, JSON.stringify({ viewport: vp.id, route: route.path, selectors: selectorsFor(route), boxes }, null, 2) + '\n')
          console.log(`  ${vp.id.padEnd(10)} ${route.path.padEnd(10)} ${update ? 'baseline written' : 'BASELINE MISSING — written now (compare needs a second run)'}  ${Object.keys(boxes).length} selectors`)
          if (!update) missing++
          continue
        }
        const prev = JSON.parse(readFileSync(file, 'utf8')).boxes
        const diffs = []
        for (const key of new Set([...Object.keys(prev), ...Object.keys(boxes)])) {
          const a = prev[key]
          const b = boxes[key]
          if (a === undefined || b === undefined) {
            diffs.push(`${key}: ${fmt(a)} -> ${fmt(b)} (${a === undefined ? 'selector is new' : 'selector no longer matches'})`)
            continue
          }
          if (a === null || b === null) {
            if (a !== b) diffs.push(`${key}: ${fmt(a)} -> ${fmt(b)} (presence changed)`)
            continue
          }
          if (Array.isArray(a[0])) {
            for (let i = 0; i < Math.max(a.length, b.length); i++) {
              const d = delta(a[i], b[i])
              if (d) diffs.push(`${key}[${i}]: ${fmt(a[i])} -> ${fmt(b[i])} (${d})`)
            }
            continue
          }
          const d = delta(a, b)
          if (d) diffs.push(`${key}: ${fmt(a)} -> ${fmt(b)} (${d})`)
        }
        same += diffs.length === 0 ? 1 : 0
        deltas += diffs.length
        console.log(`  ${vp.id.padEnd(10)} ${route.path.padEnd(10)} ${diffs.length ? 'DRIFT' : 'same '}  ${Object.keys(boxes).length} selectors`)
        for (const d of diffs) console.log(`      ${route.path} ${d}`)
      }
    }
  } finally {
    if (cdp) cdp.close()
    try {
      chrome.proc.kill('SIGKILL')
    } catch {
      /* ignore */
    }
  }

  if (update) {
    console.log(`\nbaselines rewritten under ${BASELINE_DIR}`)
    return 0
  }
  if (missing) {
    console.log(`\nDRIFT — ${missing} route/viewport baseline file(s) did not exist and were just created. Re-run to compare.`)
    return 3
  }
  if (deltas) {
    console.log(`\nDRIFT — ${deltas} selector delta(s); ${same}/${VIEWPORTS.length * ROUTES.length} snapshots identical.`)
    return 1
  }
  console.log(`\nPASS — ${same}/${VIEWPORTS.length * ROUTES.length} snapshots identical to baseline.`)
  return 0
}

const fmt = (b) => (b === undefined ? 'absent' : b === null ? 'null' : Array.isArray(b[0]) ? `[${b.map(fmt).join(' ')}]` : `[${b.join(',')}]`)

function delta(a, b) {
  if (a === null || b === null || !a || !b) return null
  const parts = ['x', 'y', 'w', 'h'].map((k, i) => (a[i] === b[i] ? null : `${k}${b[i] - a[i] > 0 ? '+' : ''}${b[i] - a[i]}`)).filter(Boolean)
  return parts.length ? parts.join(' ') : null
}

// captureBoxes builds the in-page expression; this is the half that runs it.
async function evalBoxes(cdp, route) {
  const boxes = await evalIn(cdp, captureBoxes(selectorsFor(route)))
  if (!boxes || typeof boxes !== 'object') throw new Error(`box capture failed on ${route.path}: ${JSON.stringify(boxes)}`)
  return boxes
}

main()
  .then((code) => process.exit(code))
  .catch((e) => {
    console.error(`error: ${e && e.message ? e.message : e}`)
    process.exit(1)
  })
