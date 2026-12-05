#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Live proof of the cost feature against a running studio, in the browser the studio actually
 * serves — the part a component test cannot claim: that the runs rail and the simplified view read
 * the SAME figure off the SAME run, that the figure is steps x the configured price, and that a
 * model nobody priced shows no money at all on either surface.
 *
 *   CHROME_BIN=/usr/bin/google-chrome-stable node scripts/cost-probe.mjs \
 *     [--base http://127.0.0.1:5173] [--price 0.013] [--run-timeout 240] [--out /tmp/cost-probe]
 *
 * It PUTs a price for the active model through /api/cost-settings (the same origin the page uses),
 * runs one simulate from the simplified view, reads both surfaces, then empties the price map and
 * re-reads them through the settings rail's reload. The price map the backend held before the probe
 * is restored on the way out. Exits non-zero on any failed check.
 */
import { spawn } from 'node:child_process'
import net from 'node:net'
import { mkdirSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'

const CHROME = process.env.CHROME_BIN ?? '/usr/bin/google-chrome-stable'
const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const BASE = opt('base', 'http://127.0.0.1:5173')
const PRICE = Number(opt('price', 0.013))
const RUN_TIMEOUT = Number(opt('run-timeout', 240))
const OUT = resolve(opt('out', '/tmp/cost-probe'))

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const freePort = () =>
  new Promise((res, rej) => {
    const s = net.createServer()
    s.on('error', rej)
    s.listen(0, '127.0.0.1', () => {
      const { port } = s.address()
      s.close(() => res(port))
    })
  })

mkdirSync(OUT, { recursive: true })

const port = await freePort()
const profile = `/tmp/cost-probe-${process.pid}`
const proc = spawn(CHROME, ['--headless=new', '--disable-gpu', '--no-sandbox', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, 'about:blank'], { stdio: 'ignore' })
const stop = () => {
  try {
    proc.kill('SIGKILL')
  } catch {
    /* already gone */
  }
  spawn('pkill', ['-f', profile], { stdio: 'ignore' })
}
process.on('exit', stop)

for (let i = 0; i < 120; i++) {
  try {
    if ((await fetch(`http://127.0.0.1:${port}/json/version`)).ok) break
  } catch {
    /* not up yet */
  }
  await sleep(250)
}

const target = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' })).json()
const ws = new WebSocket(target.webSocketDebuggerUrl)
await new Promise((r) => ws.addEventListener('open', r, { once: true }))

let seq = 1
const pending = new Map()
const problems = []
ws.addEventListener('message', (ev) => {
  let msg
  try {
    msg = JSON.parse(ev.data)
  } catch {
    return
  }
  if (msg.id && pending.has(msg.id)) {
    const { res, rej } = pending.get(msg.id)
    pending.delete(msg.id)
    msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result)
  }
  if (msg.method === 'Runtime.consoleAPICalled' && msg.params.type === 'error') {
    problems.push(`[error] ` + msg.params.args.map((a) => a.value ?? a.description ?? '').join(' '))
  }
  if (msg.method === 'Runtime.exceptionThrown') {
    problems.push('[exception] ' + (msg.params.exceptionDetails?.exception?.description ?? msg.params.exceptionDetails?.text))
  }
})
const send = (method, params = {}) =>
  new Promise((res, rej) => {
    const id = seq++
    pending.set(id, { res, rej })
    ws.send(JSON.stringify({ id, method, params }))
  })
const evalJs = async (expression) => (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result?.value

await send('Page.enable')
await send('Runtime.enable')
await send('Emulation.setDeviceMetricsOverride', { width: 1600, height: 1000, deviceScaleFactor: 1, mobile: false })

const fails = []
const check = (ok, what, detail = '') => {
  console.log(`${ok ? 'ok  ' : 'FAIL'}  ${what}${detail ? `  — ${detail}` : ''}`)
  if (!ok) fails.push(what)
}
const shoot = async (name) => {
  const { data } = await send('Page.captureScreenshot', { format: 'png' })
  writeFileSync(`${OUT}/${name}.png`, Buffer.from(data, 'base64'))
}

/** Read the money the page shows for the run it is displaying, from every surface that shows it. */
const readMoney = () =>
  evalJs(`(() => {
    const txt = (sel) => [...document.querySelectorAll(sel)].map((e) => e.innerText.replace(/\\s+/g, ' ').trim())
    const bar = document.querySelector('.runbar')
    return JSON.stringify({
      running: (() => { const g = document.querySelector('.gen__left .cbtn--go'); return g ? /Running/.test(g.innerText) : null })(),
      barText: bar ? bar.innerText.replace(/\\s+/g, ' ').trim() : null,
      barMoney: bar ? [...bar.querySelectorAll('b')].map((b) => b.innerText.trim()).filter((t) => t.includes('$')) : [],
      rows: txt('.runrow__m'),
      railRows: txt('.hist__m'),
      notify: txt('.q-notification'),
    })
  })()`)

const click = (selector, matchText) =>
  evalJs(`(() => {
    const els = [...document.querySelectorAll(${JSON.stringify(selector)})]
    const el = ${matchText ? `els.find((e) => e.innerText.includes(${JSON.stringify(matchText)}))` : 'els[0]'}
    if (!el) return 'no-target'
    el.click()
    return 'clicked'
  })()`)

/** Same-origin fetch from inside the page, so the probe PUTs through the proxy the UI uses. */
const api = (path, init) =>
  evalJs(`fetch(${JSON.stringify(path)}, ${JSON.stringify(init ?? {})}).then((r) => r.json().then((b) => ({ status: r.status, body: b })))`)

const boot = async () => {
  await send('Page.navigate', { url: BASE + '/' })
  for (let i = 0; i < 60; i++) {
    await sleep(500)
    if (await evalJs(`!!document.querySelector('.rail__b, .seg__b')`)) break
  }
  await sleep(1200)
}

const openRunsRail = () =>
  evalJs(`(() => {
    const b = [...document.querySelectorAll('.rail__b')].find((e) => e.querySelector('i')?.textContent.trim() === 'history')
    if (!b) return 'no-target'
    b.click()
    return 'clicked'
  })()`)

await boot()

// ---- what the studio is running, and what it held for prices before this probe ------------------
const status = (await api('/api/status')).body
const before = (await api('/api/cost-settings')).body
console.log(`studio   model ${status.model}  configured ${status.configured}`)
console.log(`prices   before ${JSON.stringify(before.prices)}`)

const put = await api('/api/cost-settings', {
  method: 'PUT',
  headers: { 'content-type': 'application/json' },
  body: JSON.stringify({ prices: { [status.model]: PRICE } }),
})
check(put.status === 200 && put.body.ok === true && put.body.settings?.prices?.[status.model] === PRICE, 'PUT /api/cost-settings stores the price for the active model', JSON.stringify(put.body))

await boot()
const loaded = await api('/api/cost-settings')
check(loaded.body.prices[status.model] === PRICE, 'the price survives a reload (it is the backend’s, not the page’s)', JSON.stringify(loaded.body.prices))

// Run from the simplified view, so the run bar and the previous-runs row are both on screen.
check((await click('.seg__b', 'Simplified')) === 'clicked', 'switched to the simplified view')
await sleep(400)
check((await click('.gen__left .cbtn--go')) === 'clicked', 'pressed Run in the simplified view')
await sleep(1500)

// While the run is in flight the bar has nothing measured to show: no endpoint streams a token or
// cost figure into state.progress, so its 0 initialisers are placeholders, not a free run.
const inflight = JSON.parse(await readMoney())
check(inflight.running === true, 'the run was in flight when the mid-run read was taken', inflight.barText ?? 'no read')
check((inflight.barMoney ?? []).length === 0, 'the in-flight run bar shows no money (progress reports none)', inflight.barText ?? '')
check(!/tok/.test(inflight.barText ?? ''), 'the in-flight run bar shows no token count either', inflight.barText ?? '')

// The list this run lands in is the history list, so completion is a row appearing, not one existing.
const baseRows = JSON.parse(await readMoney()).rows.length
let done = null
for (let i = 0; i < RUN_TIMEOUT / 3; i++) {
  await sleep(3000)
  done = JSON.parse(await readMoney())
  const finished = /Goal reached|Run stopped/.test((done.notify ?? []).join(' '))
  if (done.running === false && (done.rows.length > baseRows || finished)) break
}
await shoot('priced-simplified')
check(!!done && done.running === false, `the simulate finished within ${RUN_TIMEOUT}s`, done?.barText ?? 'no read')
const notify = (done?.notify ?? []).join(' ')
check(!/Nothing to run/i.test(notify), 'the run was not refused as nothing-to-run', notify)

const barMoney = done?.barMoney ?? []
const rowMoney = (done?.rows ?? []).flatMap((t) => t.match(/\$[\d.]+/g) ?? [])
check(barMoney.length === 1, 'the run bar shows exactly one money figure', JSON.stringify(barMoney))
// The list holds the session's history, not just this run, so the claim is that every row that
// shows money shows the same figure — one row per run, all priced the same way.
check(rowMoney.length >= 1 && rowMoney.every((v) => v === barMoney[0]), 'every previous-runs money figure matches the bar', JSON.stringify(rowMoney))

// ---- the same figure on the runs rail, and the arithmetic behind it ------------------------------
check((await click('.seg__b', 'Canvas')) === 'clicked', 'switched back to the canvas view')
await sleep(400)
check((await openRunsRail()) === 'clicked', 'opened the runs rail')
await sleep(600)
await shoot('priced-rail')
const priced = JSON.parse(await readMoney())
const railMoney = (priced.railRows ?? []).flatMap((t) => t.match(/\$[\d.]+/g) ?? [])
check(railMoney.length >= 1, 'the runs rail shows a money figure', JSON.stringify(priced.railRows ?? []))
check(railMoney[0] === barMoney[0] && railMoney[0] === rowMoney[0], 'the new run reads the SAME figure on rail, bar and row', `rail ${railMoney[0]} · bar ${barMoney[0]} · row ${rowMoney[0]}`)

// Steps come from the run's own step list; the price from the backend. The figure must be their product.
const steps = await evalJs(`(() => {
  const rows = [...document.querySelectorAll('.hist__m p')]
  const t = (rows.length ? rows[0].innerText : document.querySelector('.runrow')?.innerText) || ''
  const m = t.match(/([^·]+→[^·]+)/)
  return m ? m[1].split('→').length : 0
})()`)
const shown = Number(String(railMoney[0] ?? '').replace('$', ''))
const expected = steps * PRICE
check(steps > 0, 'the run named its steps for the arithmetic to run on', String(steps))
check(Math.abs(shown - expected) < 5e-4, 'the figure is steps x price', `${steps} x ${PRICE} = ${expected.toFixed(3)} vs shown ${railMoney[0]}`)

// ---- unpriced case: the same run, with nothing configured ------------------------------------------
const cleared = await api('/api/cost-settings', {
  method: 'PUT',
  headers: { 'content-type': 'application/json' },
  body: JSON.stringify({ prices: {} }),
})
check(cleared.status === 200 && cleared.body.ok === true && Object.keys(cleared.body.settings?.prices ?? {}).length === 0, 'PUT with an empty map clears the price', JSON.stringify(cleared.body))

// Opening the settings rail is what re-reads the map, so the page adopts the clearing without a reload.
check((await click('.rail__b[aria-label="Settings"]')) === 'clicked', 'opened the settings rail (which reloads the prices)')
await sleep(800)
const afterSettings = await api('/api/cost-settings')
check(Object.keys(afterSettings.body.prices).length === 0, 'the backend holds no prices now', JSON.stringify(afterSettings.body.prices))
// A run's cost is computed once, when its row is mapped, so clearing prices does not re-price the
// rows already on screen — it re-prices them the next time the history is read. Printed, not asserted:
// the simplified rows are read through textContent because that view is hidden while the rail is open.
const inSession = await evalJs(`JSON.stringify([...document.querySelectorAll('.runrow__m')].map((e) => e.textContent))`)
console.log(`note   rows still on screen after the price was cleared, before any reload: ${inSession}`)

await boot()
check((await click('.seg__b', 'Canvas')) === 'clicked', 'back to the canvas view after the reload')
check((await openRunsRail()) === 'clicked', 'reopened the runs rail after the prices were cleared')
await sleep(600)
await shoot('unpriced-rail')
const unpriced = JSON.parse(await readMoney())
check((unpriced.railRows ?? []).every((t) => !t.includes('$')), 'the runs rail shows NO money for an unpriced model', JSON.stringify(unpriced.railRows ?? []))

check((await click('.seg__b', 'Simplified')) === 'clicked', 'switched to the simplified view')
await sleep(600)
await shoot('unpriced-simplified')
const unpricedApp = JSON.parse(await readMoney())
check((unpricedApp.barMoney ?? []).length === 0, 'the run bar shows NO money for an unpriced model', JSON.stringify(unpricedApp.barText))
check((unpricedApp.rows ?? []).every((t) => !t.includes('$')), 'the previous-runs row shows NO money for an unpriced model', JSON.stringify(unpricedApp.rows ?? []))

const restore = await api('/api/cost-settings', {
  method: 'PUT',
  headers: { 'content-type': 'application/json' },
  body: JSON.stringify({ prices: before.prices ?? {} }),
})
console.log(`restore  ${JSON.stringify(restore.body?.settings?.prices ?? {})} (was ${JSON.stringify(before.prices)})`)

problems.forEach((p) => console.log('  ' + p))
fails.forEach((f) => console.log('FAILED CHECK  ' + f))
console.log(fails.length || problems.length ? `FAIL — ${fails.length} check(s), ${problems.length} console error(s)` : 'PASS — cost feature live-consistent across both surfaces')
process.exit(fails.length || problems.length ? 1 : 0)
