// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
//
// Viewport matrix: the frame invariants of layout-contract.mjs, re-run at every viewport the shell
// is expected to survive. One script, one Chrome, one tab — the matrix walks
// viewport → route → check, and the only thing that changes between runs is the emulated window.
//
// Two things this reports that the single-viewport contract cannot:
//   - an invariant that holds at 1440 and breaks at 390. Those are listed in EXCEPTIONS below with a
//     reason, because an unexplained skip is how a real defect becomes invisible; an entry whose
//     check now PASSES is reported as a stale exception, so the table cannot rot.
//   - horizontal fit. The 9 invariants are all vertical (document scroll, chrome pinned, canvas
//     inside the frame), so a shell whose header is simply wider than the window passes every one of
//     them. `fit` measures it and the run prints it as a FINDINGS table — measurements, not a verdict,
//     because fixing a small-width layout is a ruling, not a script's decision.
//
// Nothing here starts, restarts or kills the dev server; it is read-only against BASE.

import { BASE, CHECKS, ROUTES, launchChrome, measureRoute, openPage, probeBase, probeTarget } from './layout-harness.mjs'

// The contract's own window is kept as the reference row: a small-width failure only means something
// next to the size where the same check is clean.
const VIEWPORTS = [
  { id: '1440x900', w: 1440, h: 900 },
  { id: '1280x800', w: 1280, h: 800 },
  { id: '2560x1440', w: 2560, h: 1440 },
  { id: '768x1024', w: 768, h: 1024 },
  { id: '390x844', w: 390, h: 844 },
]

/**
 * Invariants this shell is ruled not to meet at a given window, each with the reason it is allowed.
 * Empty means nothing is excused. A check that fails here is reported as EXC, not PASS — the point is
 * to record the gap, not to hide it.
 */
const EXCEPTIONS = []

const findException = (vpId, path, check) => EXCEPTIONS.find((e) => e.viewport === vpId && e.route === path && e.check === check)

async function main() {
  const blocked = probeBase() ?? (await probeTarget())
  if (blocked) {
    console.log(`skipped: ${blocked}`)
    return 2
  }

  console.log(`viewport matrix: ${CHECKS.length} invariants x ${ROUTES.length} routes x ${VIEWPORTS.length} windows against ${BASE}`)
  console.log('')

  const chrome = await launchChrome('layout-viewports')
  let cdp
  const failures = []
  const findings = []
  const fitSeen = new Map()
  const stale = []
  let excUsed = 0
  let ranTotal = 0

  try {
    cdp = await openPage(chrome)
    for (const vp of VIEWPORTS) {
      let ok = 0
      let ran = 0
      let exc = 0
      let bad = 0
      for (const route of ROUTES) {
        const m = await measureRoute(cdp, route, vp)
        const applicable = CHECKS.filter((c) => c.when(route))
        ran += applicable.length
        const failed = applicable.filter((c) => !c.pass(m))
        const excised = failed.filter((c) => findException(vp.id, route.path, c.name))
        for (const c of excised) {
          exc++
          excUsed++
          findings.push(`${vp.id}  ${route.path}  EXC  ${c.name} — ${findException(vp.id, route.path, c.name).reason}`)
        }
        for (const c of failed.filter((c) => !excised.includes(c))) {
          bad++
          failures.push(`${vp.id}  ${route.path}  ${c.name}: ${c.expect} [${c.detail(m)}]`)
        }
        ok += applicable.length - failed.length
        // An exception nobody needed is a table entry that has outlived the defect it described.
        for (const e of EXCEPTIONS.filter((e) => e.viewport === vp.id && e.route === route.path)) {
          const check = applicable.find((c) => c.name === e.check)
          if (check && check.pass(m) && !excised.includes(check)) stale.push(`${vp.id}  ${route.path}  ${e.check}`)
        }
        for (const f of m.fit ?? []) {
          // One line per distinct overflow, not per route: the header is the shell's, so the same
          // overflow measured on five routes is one defect observed five times.
          const key = `${vp.id}|${f.worst ? `${f.worst.tag}.${f.worst.cls}@${f.worst.right}` : `${f.sel}@${f.right}`}`
          const seen = fitSeen.get(key)
          if (seen) {
            seen.routes.add(route.path)
            continue
          }
          fitSeen.set(key, { vp: vp.id, routes: new Set([route.path]), f, win: m.innerWidth })
        }
        const flags = m.docScrollW || m.scrolledToX ? ` hscroll doc=${m.docScrollW}px moved=${m.scrolledToX}px` : ''
        console.log(
          `  ${vp.id.padEnd(10)} ${route.path.padEnd(10)} ${failed.length ? (excised.length === failed.length ? 'EXC ' : 'FAIL') : 'PASS'}  ` +
            `scroll=${m.scrolledTo}px header=${m.header ? m.header.height : '-'}px status=${m.footer ? m.footer.height : '-'}px ` +
            `canvas=${m.canvas ? m.canvas.width + 'x' + m.canvas.height : 'none'}${flags}`,
        )
      }
      ranTotal += ran
      // The denominator is what actually ran: the canvas invariants have no subject on a pane route.
      console.log(`  ${vp.id.padEnd(10)} → ${ok}/${ran} invariant checks run clean, ${CHECKS.length * ROUTES.length - ran} not applicable, ${exc} excused, ${bad} failed`)
      console.log('')
    }
  } finally {
    if (cdp) cdp.close()
    try {
      chrome.proc.kill('SIGKILL')
    } catch {
      /* ignore */
    }
  }

  const said = new Set()
  for (const { vp, routes, f, win } of fitSeen.values()) {
    const where = [...routes].join(',')
    const overflow = f.over > 1 ? `clipped ${f.over}px past the window` : f.over < -1 ? `ends ${-f.over}px short` : `flush with the window`
    const inner = f.inner > 1 ? `scrolls ${f.inner}px of its own content sideways` : 'no inner scroll'
    const who = f.worst ? ` — furthest: <${f.worst.tag}${f.worst.cls ? '.' + f.worst.cls : ''}> ${f.worst.w}px wide, right edge ${f.worst.right}` : ''
    const line = `${vp.padEnd(10)} ${where.padEnd(48)} ${f.sel.padEnd(13)} ${overflow}; ${inner}${who} (window ${win})`
    // Two selectors naming the same overflowing box (a pane surface and the stack inside it) are one
    // defect described twice; this table lists defects, not selectors.
    if (said.has(line)) continue
    said.add(line)
    findings.push(line)
  }

  if (findings.length) {
    console.log('FINDINGS (measurements; fixing small-width layout is a ruling, not a script verdict)')
    for (const line of findings) console.log(`  - ${line}`)
    console.log('')
  }
  if (stale.length) {
    console.log('STALE EXCEPTIONS (the check now passes; drop the entry or say why it stays)')
    for (const line of stale) console.log(`  - ${line}`)
    console.log('')
  }
  if (failures.length) {
    console.log(`FAIL — ${failures.length} unexcused check(s):`)
    for (const line of failures) console.log(`  - ${line}`)
    return 1
  }
  console.log(
    `PASS — ${ranTotal} invariant checks run across ${VIEWPORTS.length} windows clean (${CHECKS.length * ROUTES.length * VIEWPORTS.length - ranTotal} not applicable` +
      `${excUsed ? `, ${excUsed} excused` : ''})`,
  )
  return 0
}

main()
  .then((code) => process.exit(code))
  .catch((e) => {
    console.error(`error: ${e && e.message ? e.message : e}`)
    process.exit(1)
  })
