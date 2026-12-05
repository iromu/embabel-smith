// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
//
// Overlay layout checks: the surfaces Quasar floats outside the shell — a select's option menu, a
// run row's detail popup, a rail button's tooltip.
//
// These are exactly what the geometry snapshots and the frame invariants cannot see. A Quasar popup
// is portalled out of the app root into body, so it is not part of any route's box tree, and jsdom
// (where the shell tests live) has no layout engine to place it. Whether a popup lands inside the
// window is therefore undecidable by anything except a real browser driving the real app: click the
// real control, let Quasar position the real element, measure it.
//
// Four assertions per opened surface, all geometric:
//   portal  — the element hangs off body, not off the app root (a popup inside .frame would be
//             clipped by its overflow:hidden and could never reach the window's edge);
//   inside  — its box is within the viewport rect;
//   sized   — it has non-zero width and height (an unpositioned portal sits at 0,0 sized 0x0);
//   visible — nothing in its ancestor chain hides it (opacity/visibility).
//
// Every surface is attempted in both shell views. Where a control does not exist in a view the run
// says so from the EXCEPTIONS table below, with the reason, rather than skipping quietly. Read-only
// against the dev server: nothing here starts, restarts or stops it.

import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { BASE, evalIn, hoverIn, launchChrome, measureRoute, openPage, probeBase, probeTarget, setViewport } from './layout-harness.mjs'

const HERE = dirname(fileURLToPath(import.meta.url))

const VIEWPORTS = [
  { id: '1440x900', w: 1440, h: 900 },
  { id: '768x1024', w: 768, h: 1024 },
  { id: '390x844', w: 390, h: 844 },
]

// The shell's two views, reached the way a user reaches them: the header's segmented control.
const toApp = `[...document.querySelectorAll('.seg__b')].find(b => /Simplified/i.test(b.textContent))?.click()`
const toCanvas = `[...document.querySelectorAll('.seg__b')].find(b => /Canvas/i.test(b.textContent))?.click()`

const OVERLAYS = [
  {
    name: 'modelRoleSelect',
    what: 'the model-role q-select opens its option menu',
    probe: '.q-menu',
    settle: 500,
    open: {
      // The simplified view owns a model-role select in its own form.
      app: [toApp, `document.querySelector('.gen .q-select .q-field__control').click()`],
      // The canvas view reaches the same control through the rail panel titled "Model layer"; the
      // third rail button owns that panel.
      canvas: [toCanvas, `document.querySelectorAll('.rail__b')[2].click()`, `document.querySelector('.panel .q-select .q-field__control').click()`],
    },
  },
  {
    name: 'runRowPopup',
    what: "a run row's info button opens its popup-edit",
    probe: '.q-popup-edit',
    settle: 500,
    wait: '.runrow',
    open: {
      app: [toApp, `document.querySelector('.runrow .q-btn').click()`],
    },
  },
  {
    name: 'railTooltip',
    what: 'hovering a rail button shows its tooltip',
    probe: '.q-tooltip',
    settle: 700,
    hover: '.rail__b',
    open: {
      canvas: [toCanvas],
    },
  },
]

/**
 * View/surface pairs the shell cannot present, with the reason. A pair listed here is reported as
 * EXC instead of run; a pair that is neither run nor listed is a gap in this script, not in the app.
 */
const EXCEPTIONS = [
  {
    overlay: 'runRowPopup',
    view: 'canvas',
    reason: 'the canvas view has no run-row popup: its runs rail (.hist rows) selects a run on click and carries no q-popup-edit — the app\u2019s only run-detail popup is the simplified view\u2019s',
  },
  {
    overlay: 'railTooltip',
    view: 'app',
    reason: 'the icon rail is canvas-view markup (v-if state.view === "canvas"), so the simplified view has no rail button to hover',
  },
]

/**
 * A run row only exists once a pack is open: App.vue opens one at mount and openStoredPack calls
 * loadRuns, the only thing that fills the run list. With no studio backend behind vite's /api proxy
 * (it targets :8080, which is not the studio) both calls fail and the simplified view says "No run
 * yet" — no row, so no popup to measure. The answers come from the repo's own contract fixtures,
 * the files the contract tests assert, so their shapes cannot drift from the API without a test
 * noticing first. Everything downstream — packToNodes, runFromTrace, the row, its info button, the
 * popup and where Quasar places it — stays the app's own code, which is the point of the check.
 */
const FIXTURES = [
  // Ordered: the one-pack endpoint before the pack list, whose URL is a prefix of it.
  { match: '/api/store/packs/', file: 'stored-pack.coding.json' },
  { match: '/api/store/packs', file: 'stored-packs.json' },
  { match: '/api/traces', file: 'traces.coding.json' },
  // The boot's own four. They are not decoration: vite proxies /api to :8080, which is not the
  // studio, and an unanswered request there hangs instead of failing, so App.vue's onMounted never
  // reaches the openStoredPack call that fills the run list. Answering them is what makes the boot
  // finish inside the measurement window.
  { match: '/api/status', file: 'status.json' },
  { match: '/api/models', file: 'models.json' },
  { match: '/api/skills', file: 'skills.json' },
  { match: '/api/cost-settings', file: 'cost-settings-get.json' },
].map(({ match, file }) => ({ match, body: readFileSync(join(HERE, '..', 'test-fixtures', 'api', file), 'utf8') }))

async function seedFixtures(cdp) {
  // Serialized once, into the injected source: `body` stays the fixture file's text, so the page
  // hands the app the object the endpoint would have, not a JSON string of it.
  const source = `(() => {
  const rules = ${JSON.stringify(FIXTURES)}
  const real = window.fetch.bind(window)
  window.fetch = (input, init) => {
    const url = typeof input === 'string' ? input : (input && input.url) || ''
    const hit = rules.find((r) => url.includes(r.match))
    if (hit) return Promise.resolve(new Response(hit.body, { status: 200, headers: { 'content-type': 'application/json' } }))
    return real(input, init)
  }
})()`
  await cdp.send('Page.addScriptToEvaluateOnNewDocument', { source })
}

/**
 * Poll until a selector exists. The run rows are not put here — they arrive from the boot's own
 * chain (open the pack, list its traces, render) — so clicking at once would race the app.
 */
async function waitFor(cdp, sel, capMs = 8000) {
  for (let waited = 0; waited <= capMs; waited += 200) {
    if (await evalIn(cdp, `Boolean(document.querySelector(${JSON.stringify(sel)}))`)) return true
    await new Promise((r) => setTimeout(r, 200))
  }
  return false
}

// Everything about one overlay element, measured in the page.
const MEASURE_OVERLAY = (probe) => `(() => {
  const el = document.querySelector(${JSON.stringify(probe)})
  if (!el) return { present: false }
  const r = el.getBoundingClientRect()
  const frame = document.querySelector('.frame')
  let portal = el
  while (portal.parentElement && portal.parentElement !== document.body) portal = portal.parentElement
  let hiddenBy = null
  for (let n = el; n && !hiddenBy; n = n.parentElement) {
    const cs = getComputedStyle(n)
    if (cs.visibility !== 'visible' || parseFloat(cs.opacity) === 0) {
      hiddenBy = n.tagName.toLowerCase() + '.' + ((typeof n.className === 'string' ? n.className : '').split(/\\s+/)[0] || '') + '@' + cs.visibility + '/' + cs.opacity
    }
  }
  return {
    present: true,
    tag: el.tagName.toLowerCase(),
    cls: (typeof el.className === 'string' ? el.className : '').trim().split(/\\s+/).slice(0, 3).join('.'),
    portal: portal === frame ? 'frame' : portal.tagName.toLowerCase() + '.' + ((typeof portal.className === 'string' ? portal.className : '').split(/\\s+/)[0] || ''),
    inBody: portal.parentElement === document.body,
    box: { x: Math.round(r.x), y: Math.round(r.y), w: Math.round(r.width), h: Math.round(r.height) },
    right: Math.round(r.right), bottom: Math.round(r.bottom),
    win: { w: window.innerWidth, h: window.innerHeight },
    opacity: getComputedStyle(el).opacity,
    visibility: getComputedStyle(el).visibility,
    hiddenBy,
  }
})()`

async function main() {
  const blocked = probeBase() ?? (await probeTarget())
  if (blocked) {
    console.log(`skipped: ${blocked}`)
    return 2
  }
  const rows = OVERLAYS.length * 2
  console.log(`overlay layout: ${OVERLAYS.length} surfaces x 2 views x ${VIEWPORTS.length} windows against ${BASE}`)
  console.log('')

  const chrome = await launchChrome('layout-overlays')
  let cdp
  const failures = []
  const excused = []
  let passed = 0
  try {
    cdp = await openPage(chrome)
    await seedFixtures(cdp)
    for (const vp of VIEWPORTS) {
      for (const overlay of OVERLAYS) {
        for (const view of ['canvas', 'app']) {
          const excuse = EXCEPTIONS.find((e) => e.overlay === overlay.name && e.view === view)
          if (excuse) {
            excused.push(`${vp.id}  ${overlay.name.padEnd(22)} ${view.padEnd(7)} EXC  ${excuse.reason}`)
            continue
          }
          const steps = overlay.open[view]
          if (!steps) {
            failures.push(`${vp.id}  ${overlay.name} [${view}]  no steps declared for this view and no exception either — add one of the two`)
            continue
          }
          // One fresh page per surface: a popup left open by the previous row would be picked up by
          // the next probe, and a surface measured over somebody else's surface proves nothing.
          await setViewport(cdp, vp.w, vp.h)
          await measureRoute(cdp, { path: '/', canvas: '.pw-canvas' }, vp, { shrink: 0 })
          if (overlay.wait) await waitFor(cdp, overlay.wait)
          const absent = []
          for (const step of steps) {
            const ok = await evalIn(cdp, `(() => { try { ${step} } catch { return false } return true })()`)
            if (!ok) absent.push('trigger absent')
          }
          if (overlay.hover) {
            const h = await hoverIn(cdp, overlay.hover)
            if (!h.ok) absent.push(`hover target unusable (${h.why})`)
          }
          await new Promise((r) => setTimeout(r, overlay.settle ?? 500))
          const m = await evalIn(cdp, MEASURE_OVERLAY(overlay.probe))
          const checks = []
          if (!m.present) {
            checks.push(['present', false, `${overlay.probe} never appeared${absent.length ? ` (${absent.join(', ')})` : ''}`])
          } else {
            checks.push(['present', true, `${m.tag}.${m.cls}`])
            checks.push(['portal', m.portal !== 'frame' && m.inBody, `portalled to ${m.portal}${m.inBody ? ' (body child)' : ' — not a body child'}`])
            checks.push([
              'inside',
              m.box.x >= -1 && m.box.y >= -1 && m.right <= m.win.w + 1 && m.bottom <= m.win.h + 1,
              `box ${m.box.w}x${m.box.h}@${m.box.x},${m.box.y} vs window ${m.win.w}x${m.win.h}` +
                (m.right > m.win.w + 1 ? ` — ${m.right - m.win.w}px past the right edge` : '') +
                (m.bottom > m.win.h + 1 ? ` — ${m.bottom - m.win.h}px past the bottom edge` : '') +
                (m.box.x < -1 ? ` — ${-m.box.x - 1}px past the left edge` : '') +
                (m.box.y < -1 ? ` — ${-m.box.y - 1}px past the top edge` : ''),
            ])
            checks.push(['sized', m.box.w > 0 && m.box.h > 0, `${m.box.w}x${m.box.h}`])
            checks.push(['visible', !m.hiddenBy, `opacity=${m.opacity} visibility=${m.visibility}${m.hiddenBy ? ` — hidden by ${m.hiddenBy}` : ''}`])
          }
          const bad = checks.filter(([, ok]) => !ok)
          if (bad.length) failures.push(...bad.map(([k, , detail]) => `${vp.id}  ${overlay.name} [${view}]  ${k}: ${detail}`))
          else passed++
          console.log(
            `  ${vp.id.padEnd(10)} ${overlay.name.padEnd(22)} ${view.padEnd(7)} ${bad.length ? 'FAIL' : 'PASS'}  ` +
              (m.present ? `${m.box.w}x${m.box.h}@${m.box.x},${m.box.y} in ${m.win.w}x${m.win.h} via ${m.portal}` : 'absent'),
          )
        }
      }
      console.log('')
    }
    for (const line of excused) console.log(`  ${line}`)
  } finally {
    if (cdp) cdp.close()
    try {
      chrome.proc.kill('SIGKILL')
    } catch {
      /* ignore */
    }
  }

  console.log('')
  if (failures.length) {
    console.log(`FAIL — ${failures.length} overlay assertion(s) failed; ${passed}/${rows * VIEWPORTS.length - excused.length} clean, ${excused.length} excused:`)
    for (const line of failures) console.log(`  - ${line}`)
    return 1
  }
  console.log(`PASS — overlay surfaces placed inside the window at every viewport (${excused.length} view/surface pairs excused)`)
  return 0
}

main()
  .then((code) => process.exit(code))
  .catch((e) => {
    console.error(`error: ${e && e.message ? e.message : e}`)
    process.exit(1)
  })
