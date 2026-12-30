// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { BASE, CHECKS, ROUTES, launchChrome, measureRoute, openPage, probeBase, probeTarget, seedApiFixtures, setViewport } from './layout-harness.mjs'

const W = Number(process.env.W ?? 1440)
const H = Number(process.env.H ?? 900)

function skipAndExit(reason) {
  console.log(`skipped: ${reason}`)
  process.exit(2)
}

async function main() {
  const blocked = probeBase() ?? (await probeTarget())
  if (blocked) skipAndExit(blocked)

  console.log(`layout contract @ ${W}x${H} against ${BASE}`)
  console.log('boot reads seeded from test-fixtures/api; canvas routes open a stored spec before measuring')

  const chrome = await launchChrome('layout-contract')
  let cdp
  try {
    cdp = await openPage(chrome)
    await setViewport(cdp, W, H)
    await seedApiFixtures(cdp)

    const vp = { w: W, h: H }
    let totalFail = 0
    const failures = []
    for (const route of ROUTES) {
      let m
      try {
        // A canvas route is measured in the state its geometry only exists in: a stored spec
        // opened through the welcome door. A route that cannot be established is a failure to
        // report, not a crash that loses the remaining routes.
        m = await measureRoute(cdp, route, vp, { spec: route.canvas !== null })
      } catch (e) {
        totalFail += 1
        failures.push(`${route.path} → measurement: ${e.message}`)
        console.log(`FAIL  ${route.path.padEnd(10)} ${e.message}`)
        continue
      }
      const applicable = CHECKS.filter((c) => c.when(route))
      const failed = applicable.filter((c) => !c.pass(m))
      totalFail += failed.length
      for (const c of failed) failures.push(`${route.path} → ${c.name}: ${c.expect} [${c.detail(m)}]`)

      const status = failed.length ? 'FAIL' : 'PASS'
      const canvasPart = m.canvas ? `canvas ${m.canvas.width}x${m.canvas.height}@${m.canvas.x},${m.canvas.y}` : 'canvas none'
      const coverPart = m.cover ? `cover ${m.cover.map((c) => c.corner).join('/')}` : 'cover none'
      console.log(
        `${status}  ${route.path.padEnd(10)} scroll=${m.scrolledTo}px(doc ${m.docScroll}px)  ` +
          `header ${m.header ? m.header.height + 'px@y' + m.header.y : '-'}  ` +
          `status ${m.footer ? m.footer.height + 'px@y' + m.footer.y : '-'}  ` +
          `${canvasPart}  band=${m.heroBand ? 'yes' : 'no'}  ${coverPart}` +
          (failed.length ? `  failed: ${failed.map((c) => c.name).join(', ')}` : ''),
      )
    }

    console.log('')
    if (totalFail === 0) {
      console.log(`PASS — all ${CHECKS.length} checks clean across ${ROUTES.length} routes`)
      return 0
    }
    console.log(`FAIL — ${totalFail} check(s) failed across ${ROUTES.length} routes:`)
    for (const line of failures) console.log(`  - ${line}`)
    return 1
  } finally {
    if (cdp) cdp.close()
    // Chrome is killed by the harness's process 'exit' handler too; this is the normal path.
    try {
      chrome.proc.kill('SIGKILL')
    } catch {
      /* ignore */
    }
  }
}

main()
  .then((code) => process.exit(code))
  .catch((e) => {
    console.error(`error: ${e && e.message ? e.message : e}`)
    process.exit(1)
  })
