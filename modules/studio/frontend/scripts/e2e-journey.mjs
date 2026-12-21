#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { spawn } from 'node:child_process'
import net from 'node:net'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const FRONTEND = path.resolve(HERE, '..')
const W = Number(process.env.W ?? 1440)
const H = Number(process.env.H ?? 900)
// Vue mounts asynchronously and VueFlow draws a frame later, so a step reads the page after a settle.
const SETTLE = Number(process.env.SETTLE ?? 800)
const BOOT_TIMEOUT_MS = Number(process.env.BOOT_TIMEOUT_MS ?? 240_000)

const children = []
function own(proc, label) {
  children.push({ proc, label })
  proc.on('exit', (code, signal) => console.log(`  ${label} exited (${signal ?? `code ${code}`})`))
  proc.on('error', (e) => console.error(`  ${label} could not start: ${e.message}`))
}
function stopChildren() {
  for (const { proc, label } of children.splice(0)) {
    try {
      proc.kill('SIGKILL')
      console.log(`  ${label} killed (pid ${proc.pid})`)
    } catch {
      /* already gone */
    }
  }
}
// Kill exactly the children this process spawned. No pattern kill: `pkill -f` over a profile or port
// string also hits a Chrome or a node someone else launched.
for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(sig, () => (stopChildren(), process.exit(130)))
process.on('exit', stopChildren)
process.on('uncaughtException', (e) => {
  console.error(`error: ${e && e.stack ? e.stack : e}`)
  stopChildren()
  process.exit(1)
})

function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer()
    srv.on('error', reject)
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address()
      srv.close(() => resolve(port))
    })
  })
}

const PORT = Number(process.env.E2E_PORT ?? 0) || (await freePort())
const BASE = `http://127.0.0.1:${PORT}`

console.log(`e2e journey @ ${W}x${H} against ${BASE} (fixtures in test-fixtures/api)`)
const mock = spawn(process.execPath, [path.join(HERE, 'mock-backend.mjs'), '--port', String(PORT)], {
  cwd: FRONTEND,
  stdio: ['ignore', 'pipe', 'pipe'],
})
own(mock, 'mock-backend')
mock.stdout.on('data', (c) => process.stdout.write(`  mock│ ${c}`))
mock.stderr.on('data', (c) => process.stderr.write(`  mock│ ${c}`))

async function ready() {
  try {
    const r = await fetch(`${BASE}/__mock/state`, { method: 'GET' })
    return r.ok
  } catch {
    return false
  }
}
// The first run builds the bundle into a directory outside the checkout, which takes a minute.
const bootedAt = Date.now()
while (!(await ready())) {
  if (Date.now() - bootedAt > BOOT_TIMEOUT_MS) {
    console.error(`error: the fixture backend never answered on ${BASE}`)
    stopChildren()
    process.exit(1)
  }
  if (mock.exitCode !== null) {
    console.error(`error: the fixture backend exited (code ${mock.exitCode}) before answering`)
    process.exit(1)
  }
  await new Promise((r) => setTimeout(r, 500))
}

// The harness reads BASE at import time, so it is set before the dynamic import.
process.env.BASE = BASE
const harness = await import('./layout-harness.mjs')
const { launchChrome, openPage, probeBase, probeTarget, setViewport, sleep } = harness

for (const blocked of [probeBase(), await probeTarget()]) {
  if (blocked) {
    console.log(`skipped: ${blocked}`)
    stopChildren()
    process.exit(2)
  }
}

const chrome = await launchChrome('e2e-journey')
const cdp = await openPage(chrome)
const evalIn = (expression) => harness.evalIn(cdp, expression)
await setViewport(cdp, W, H)
// Errors are collected from the first paint of every document, including the reload in step 7, so
// "no crash" is a fact about the whole journey rather than about the last page.
await cdp.send('Page.addScriptToEvaluateOnNewDocument', {
  source: `window.__pageErrors = [];
    window.addEventListener('error', (e) => window.__pageErrors.push(String(e.message || e.error)), true);
    window.addEventListener('unhandledrejection', (e) => window.__pageErrors.push('rejection: ' + String((e.reason && e.reason.message) || e.reason)), true);`,
})

const results = []
async function step(name, expect, run) {
  let record = { name, expect, ok: false, detail: '' }
  try {
    const r = await run()
    record = { name, expect, ok: !!r.ok, detail: r.detail ?? '' }
  } catch (e) {
    record = { name, expect, ok: false, detail: `threw: ${e.message.split('\n')[0]}` }
  }
  results.push(record)
  console.log(`${record.ok ? 'PASS' : 'FAIL'}  ${name.padEnd(26)} ${record.detail}`)
  return record
}

const q = (sel) => evalIn(`!!document.querySelector(${JSON.stringify(sel)})`)
const txt = (sel) =>
  evalIn(
    `(() => { const e = document.querySelector(${JSON.stringify(sel)}); return e ? e.innerText.replace(/\\s+/g, ' ').trim() : null })()`,
  )
const count = (sel) => evalIn(`document.querySelectorAll(${JSON.stringify(sel)}).length`)
const shellAlive = () =>
  evalIn(
    `!!(document.querySelector('.rail') || document.querySelector('.shell__head') || document.querySelector('header.q-header'))`,
  )
const pageErrors = async () => JSON.parse((await evalIn('JSON.stringify(window.__pageErrors || [])')) ?? '[]')

/** A real pointer click at the centre of whatever `expr` resolves to, so hit testing is the browser's. */
async function tap(expr) {
  const at = await evalIn(
    `(() => { const el = (${expr}); if (!el) return null;
      el.scrollIntoView({ block: 'center', inline: 'center' });
      const r = el.getBoundingClientRect();
      if (r.width < 1 || r.height < 1) return null;
      const x = Math.round(r.x + r.width / 2), y = Math.round(r.y + r.height / 2);
      const hit = document.elementFromPoint(x, y);
      const covered = hit && hit !== el && !el.contains(hit) && !hit.contains(el);
      return { x, y, inWindow: x >= 0 && y >= 0 && x <= window.innerWidth && y <= window.innerHeight,
        covered: covered ? (typeof hit.className === 'string' ? hit.className.trim().split(/\\s+/)[0] || hit.tagName.toLowerCase() : hit.tagName.toLowerCase()) : null } })()`,
  )
  if (!at) return { ok: false, why: 'absent or zero-sized' }
  if (!at.inWindow) return { ok: false, why: 'centre outside the window' }
  // A click at the centre of a covered control hits whatever floats there instead, and the page then
  // reports a mystery failure. Naming the coverer is the difference between a false failure and a
  // step that says the panel is in the way.
  if (at.covered) return { ok: false, why: `covered by .${at.covered}` }
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: at.x, y: at.y, button: 'none' })
  await cdp.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: at.x, y: at.y, button: 'left', clickCount: 1 })
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: at.x, y: at.y, button: 'left', clickCount: 1 })
  return { ok: true, at }
}

/** A key as the browser delivers it, at the window, with nothing focused. */
async function pressKey(key, code, keyCode, modifiers = 0) {
  const base = { key, code, windowsVirtualKeyCode: keyCode, nativeVirtualKeyCode: keyCode, modifiers }
  // `text` is only valid for a character key; sending it with Escape makes CDP reject the call.
  const typed = key.length === 1 ? { text: key } : {}
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyDown', ...typed, ...base })
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyUp', ...base })
}

/** Types into a focused field the way a keyboard does: select-all, then one key event per character. */
async function typeInto(sel, value) {
  const focused = await evalIn(
    `(() => { const el = document.querySelector(${JSON.stringify(sel)}); if (!el) return false; el.focus(); return document.activeElement === el })()`,
  )
  if (!focused) return { ok: false, why: 'field not focusable' }
  // Ctrl+A as a key event, so the field's own selection is what the typing replaces.
  await cdp.send('Input.dispatchKeyEvent', { type: 'rawKeyDown', key: 'a', code: 'KeyA', windowsVirtualKeyCode: 65, modifiers: 2 })
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'a', code: 'KeyA', windowsVirtualKeyCode: 65, modifiers: 2 })
  // Per-character key events, not Input.insertText: an insertText that lands while the renderer's
  // focus has not caught up with the JS focus() changes the DOM value WITHOUT any input event, so
  // Vue's v-model never sees it and a later Save PUTs the old number — the DOM and the model then
  // disagree and no DOM readback can tell. keyDown with text runs the full keyboard-to-input
  // pipeline the component is actually listening on.
  for (const ch of value) {
    const base = ch === '.' ? { key: '.', code: 'Period', windowsVirtualKeyCode: 190 } : { key: ch, code: `Digit${ch}`, windowsVirtualKeyCode: 48 + Number(ch) }
    await cdp.send('Input.dispatchKeyEvent', { type: 'keyDown', text: ch, ...base })
    await cdp.send('Input.dispatchKeyEvent', { type: 'keyUp', ...base })
  }
  const now = await until(`(() => { const el = document.querySelector(${JSON.stringify(sel)}); return !!el && el.value === ${JSON.stringify(value)} })()`, 2000)
    ? value
    : await evalIn(`(() => { const el = document.querySelector(${JSON.stringify(sel)}); return el ? el.value : null })()`)
  return { ok: now === value, now }
}

async function go(pathname = '/') {
  await cdp.send('Page.navigate', { url: `${BASE}${pathname}` })
  for (let i = 0; i < 60; i++) {
    if ((await evalIn('document.readyState')) === 'complete') break
    await sleep(120)
  }
  await sleep(SETTLE)
}

async function until(expr, ms = 8000) {
  const t0 = Date.now()
  while (Date.now() - t0 < ms) {
    if (await evalIn(expr)) return true
    await sleep(150)
  }
  return false
}

const mockLog = async () => (await fetch(`${BASE}/__mock/log`)).json()
const mockState = async () => (await fetch(`${BASE}/__mock/state`)).json()
const logCount = async (method, pathStart) => (await mockLog()).log.filter((e) => e.method === method && e.path.startsWith(pathStart)).length
/** Waits until the backend has seen one more call to that route than `after`. */
async function waitLog(method, pathStart, after, ms = 6000) {
  const t0 = Date.now()
  while (Date.now() - t0 < ms) {
    if ((await logCount(method, pathStart)) > after) return true
    await sleep(200)
  }
  return false
}
/** Polls the mock's live price map until the model holds `value` — the PUT applies after it is logged. */
async function waitHeld(value, ms = 5000) {
  const t0 = Date.now()
  while (Date.now() - t0 < ms) {
    if ((await mockState()).prices?.[MODEL] === value) return true
    await sleep(150)
  }
  return false
}
async function scenario(kind, route) {
  const res = await fetch(`${BASE}/__mock/scenario?${kind}=${encodeURIComponent(route)}`, { method: 'POST' })
  return res.json()
}

const MODEL = 'Qwen-instruct'
const PRICE_BOX = `input[aria-label="Price per step for ${MODEL}"]`
const RUNS_RAIL = `[...document.querySelectorAll('.rail .rail__b')][1]`

/**
 * The welcome screen's stored-specs door: open the dialog, press the coding row, and the studio
 * draws the pack on the canvas. This is the journey's route into the workspace — the boot no longer
 * auto-opens a pack, it lands on the welcome screen, so every step that needs a canvas opens one.
 */
async function openCodingPack() {
  const door = await tap(`document.querySelector('[data-test="welcome-open"]')`)
  if (!door.ok) return { ok: false, detail: `door ${door.why}` }
  const dialog = await until(`!!document.querySelector('[data-test="welcome-spec"]')`, 5000)
  // The dialog's card animates in: the row exists before it has a box, and its box moves while the
  // card scales. Poll until the row's rect stops changing, so the press lands where the row settles
  // rather than on a zero rect mid-transition.
  const laid = await until(`(() => {
    const el = document.querySelector('[data-test="welcome-spec"][data-pack="coding"]')
    if (!el) return false
    const r = el.getBoundingClientRect()
    if (r.height < 1) return false
    const key = [r.x, r.y, r.width, r.height].map((v) => Math.round(v)).join(',')
    const settled = window.__packRowRect === key
    window.__packRowRect = key
    return settled
  })()`, 5000)
  const row = await tap(`document.querySelector('[data-test="welcome-spec"][data-pack="coding"]')`)
  // The canvas always holds the default graph, so "a node exists" proves nothing; the rail is the
  // canvas view's own chrome and appears only once the open has switched the view to it.
  const canvas = await until(`!!document.querySelector('.rail')`, 8000)
  // The rail appears the instant the view switches, but the dialog leaves on a transition: a click
  // taken before the backdrop is gone reads as covered by it. Wait the backdrop out.
  const closed = await until(`!document.querySelector('.q-dialog__backdrop')`, 4000)
  return {
    ok: dialog && laid && row.ok && canvas && closed,
    detail: `dialog=${dialog} laid=${laid} row=${row.ok ? 'clicked' : row.why} canvas=${canvas} closed=${closed} nodes=${await count('.vue-flow__node')}`,
  }
}

// The boot curtain (splash) checks the model, the database and the agents' count, then hands off to
// the welcome screen. The splash is transient, so its sighting is recorded as evidence rather than
// required; the welcome screen is the durable proof the boot settled and the calls arrived.
await step(
  'boot',
  'the boot curtain hands off to the welcome screen and the boot calls arrive',
  async () => {
    await cdp.send('Page.navigate', { url: `${BASE}/` })
    await sleep(250)
    let sawSplash = false
    try {
      sawSplash = await until(`!!document.querySelector('[data-test="splash-screen"]')`, 4000)
    } catch {
      /* a navigation race only costs the splash sighting, not the step */
    }
    const welcomed = await until(`!!document.querySelector('[data-test="welcome-screen"]')`, 30000)
    const framed = await until(`!!document.querySelector('.shell__head')`, 5000)
    const errs = await pageErrors()
    const seen = {}
    for (const [method, pathStart] of [
      ['GET', '/api/status'],
      ['GET', '/api/models'],
      ['GET', '/api/skills'],
      ['GET', '/api/sources'],
      ['GET', '/api/store/packs'],
      ['GET', '/api/store/agents-packs'],
      ['GET', '/api/store/specs'],
      ['GET', '/api/cost-settings'],
    ])
      seen[pathStart] = (await logCount(method, pathStart)) > 0
    const missing = Object.entries(seen)
      .filter(([, ok]) => !ok)
      .map(([p]) => p)
    return {
      ok: welcomed && framed && missing.length === 0 && errs.length === 0,
      detail: `splash=${sawSplash} welcome=${welcomed} head=${framed} calls=${Object.values(seen).filter(Boolean).length}/8 pageErrors=${errs.length}${missing.length ? ` missing ${missing.join(',')}` : ''}${errs.length ? ` ${errs[0]}` : ''}`,
    }
  },
)

await step('open stored pack', 'the welcome door opens a stored pack onto the canvas, and the header menu reads the same store', async () => {
  const opened = await openCodingPack()
  // Opening the pack fetches its graph and, behind it, its run history — the traces call is what the
  // run-history step later reads, so it is proved here rather than assumed.
  const packCall = await waitLog('GET', '/api/store/packs/coding', 0, 6000)
  const tracesCall = await waitLog('GET', '/api/traces', 0, 6000)
  // The header's own door: the same store behind a menu instead of a dialog. It lists the pack that
  // just opened, so the menu reads the store rather than a stale list.
  const menuBtn = await tap(`document.querySelector('button[aria-label="Open a pack from the database"]')`)
  const menu = await until(`!!document.querySelector('.q-menu .q-item')`, 4000)
  const listed = await evalIn(`[...document.querySelectorAll('.q-menu .q-item')].some((el) => el.textContent.includes('coding'))`)
  await pressKey('Escape', 'Escape', 27)
  await until(`!document.querySelector('.q-menu')`, 2000)
  return {
    ok: opened.ok && packCall && tracesCall && menuBtn.ok && menu && listed,
    detail: `${opened.detail} pack=${packCall} traces=${tracesCall} header menu=${menuBtn.ok ? 'ok' : menuBtn.why} lists coding=${listed}`,
  }
})

await step('runs rail', 'the runs panel lists the stored runs with the figures the studio really has', async () => {
  await tap(RUNS_RAIL)
  const title = await txt('.panel__h b')
  const rows = await count('.hist')
  const first = (await txt('.hist')) ?? ''
  const honest = !/undefined|NaN|\$0\.000/.test(first)
  // The panel floats over the canvas, so leaving it open would make the canvas steps prove nothing.
  await tap(`document.querySelector('button[aria-label="Close panel"]')`)
  await sleep(300)
  return {
    ok: title === 'Run history' && rows === 3 && /\d+\.\d+s/.test(first) && first.includes('$0.030') && honest,
    detail: `panel="${title}" rows=${rows} first="${first}"`,
  }
})

await step('zoom + inspector', 'zoom changes the viewport and a node click opens the inspector', async () => {
  // vue-flow writes its pan/zoom transform to the transformation pane; the viewport element itself
  // keeps transform:none, so measuring the viewport would always read 1.000 and prove nothing.
  const scale = () =>
    evalIn(
      `(() => { const el = document.querySelector('.vue-flow__transformationpane') || document.querySelector('.vue-flow__viewport'); if (!el) return null;
        const t = getComputedStyle(el).transform; return t === 'none' ? 1 : new DOMMatrix(t).a })()`,
    )
  const before = await scale()
  // The previous step's open report is still on screen and floats over the canvas controls; let it
  // expire before the zoom press, or the hit test names the notification as the coverer.
  await until(`document.querySelectorAll('.q-notification').length === 0`, 10000)
  const zoomed = await tap(`document.querySelector('button[aria-label="Zoom in"]')`)
  await sleep(600)
  const after = await scale()
  // Only a node whose centre resolves to itself (or its own contents) can be clicked honestly; the
  // pack panel floats over the left of the canvas, and a click there would hit the panel's list.
  const node = await tap(
    `[...document.querySelectorAll('.vue-flow__node')].find((n) => { const r = n.getBoundingClientRect(); const h = document.elementFromPoint(Math.round(r.x + r.width / 2), Math.round(r.y + r.height / 2)); return h && (n.contains(h) || h === n) })`,
  )
  const inspector = await until(`!!document.querySelector('aside.insp')`, 4000)
  const body = (await txt('aside.insp')) ?? ''
  return {
    ok: zoomed.ok && after !== null && before !== null && after > before && node.ok && inspector && body.length > 20,
    detail: `zoom ${before && before.toFixed(3)}->${after && after.toFixed(3)} (${zoomed.ok ? 'clicked' : zoomed.why}) node=${node.ok ? 'clicked' : node.why} inspector=${inspector} body=${body.length} chars`,
  }
})

await step('simplified run', 'the simplified view runs the pack and reports a verdict', async () => {
  const tab = await tap(`[...document.querySelectorAll('.seg [role="tab"]')].find((b) => /Simplified/i.test(b.textContent))`)
  if (!tab.ok) return { ok: false, detail: `simplified tab ${tab.why}` }
  await sleep(400)
  const before = await logCount('POST', '/api/simulate')
  const pressed = await tap(
    `[...document.querySelectorAll('.cbtn--go')].find((b) => b.offsetWidth > 0 && /Run/.test(b.textContent))`,
  )
  // Wait for the call itself, not for a notification: an earlier step's notify is still on screen and
  // would satisfy a notification-only wait with the wrong verdict.
  const ran = await waitLog('POST', '/api/simulate', before, 8000)
  await sleep(400)
  const after = await logCount('POST', '/api/simulate')
  const notify = (await evalIn(`[...document.querySelectorAll('.q-notification')].map((n) => n.innerText.replace(/\\s+/g, ' ')).join(' | ')`)) ?? ''
  return {
    ok: pressed.ok && ran && after > before && /Goal reached|Run stopped/.test(notify),
    detail: `simulate ${before}->${after} run=${pressed.ok ? 'clicked' : pressed.why} notify="${notify}"`,
  }
})

await step('price save', 'the settings panel edits the price map and PUTs it to the backend', async () => {
  await tap(`[...document.querySelectorAll('.seg [role="tab"]')].find((b) => /Canvas/i.test(b.textContent))`)
  await sleep(400)
  const rail = await tap(`document.querySelector('.rail__b[aria-label="Settings"]')`)
  // Opening the settings rail fires its own GET /api/cost-settings, and the draft is rebuilt from
  // that response — typing before it lands is silently undone (the box flips back and Save PUTs
  // the old number). Wait for the rail's read, then for the box to show it.
  const railGet = await logCount('GET', '/api/cost-settings')
  await waitLog('GET', '/api/cost-settings', railGet, 4000)
  const box = await until(`!!document.querySelector(${JSON.stringify(PRICE_BOX)})`, 4000)
  const shown = await evalIn(`(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); return el ? el.value : null })()`)
  const typed = await typeInto(PRICE_BOX, '0.02')
  // Settle the field before the button: blur runs any change-path before Save's click handler.
  await evalIn(`(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); if (el) el.blur(); return 1 })()`)
  const before = await logCount('PUT', '/api/cost-settings')
  const save = await tap(`[...document.querySelectorAll('button')].find((b) => /Save prices/.test(b.textContent))`)
  const arrived = await waitLog('PUT', '/api/cost-settings', before, 6000)
  // Neither side may be read at one instant after the PUT "arrived": the mock logs the request
  // before it applies the map, and the page adopts the response echo asynchronously. Poll the
  // backend until it holds the new price, then poll the box.
  const heldOk = await waitHeld(0.02, 5000)
  const held = (await mockState()).prices?.[MODEL]
  const boxSettled = await until(`(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); return !!el && el.value === '0.02' })()`, 3000)
  const boxNow = await evalIn(`(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); return el ? el.value : null })()`)
  // costLog is what the mock actually took in per PUT, unlike the request log's body field.
  const cost = ((await mockLog()).costLog ?? []).pop()
  const sent = cost?.prices?.['Qwen-instruct'] ?? 'none'
  return {
    ok: rail.ok && box && shown === '0.01' && typed.ok && save.ok && arrived && sent === 0.02 && heldOk && boxSettled,
    detail: `box showed ${shown} typed ${typed.now ?? typed.why} save=${save.ok ? 'clicked' : save.why} put arrived=${arrived} says ${sent} backend holds ${held} box now ${boxNow}`,
  }
})

await step('reprice reload', 'after a reload the welcome screen stands again, and the run rows are priced from the backend', async () => {
  await go('/')
  // A reload is a fresh boot: it lands on the welcome screen, not on a pre-loaded canvas. The pack
  // is opened through the door again, and the run rows are then priced from the backend's map.
  const backAtWelcome = await until(`!!document.querySelector('[data-test="welcome-screen"]')`, 30000)
  const opened = await openCodingPack()
  await tap(RUNS_RAIL)
  const rows = await count('.hist')
  const first = (await txt('.hist')) ?? ''
  const second = (await evalIn(`(() => { const r = document.querySelectorAll('.hist')[1]; return r ? r.innerText.replace(/\\s+/g,' ').trim() : null })()`)) ?? ''
  return {
    ok: backAtWelcome && opened.ok && rows === 3 && first.includes('$0.060') && second.includes('$0.040'),
    detail: `welcome=${backAtWelcome} ${opened.detail} rows=${rows} 3-step run "${first}" 2-step run "${second}" (3 and 2 steps at $0.020)`,
  }
})

await step('R shortcut', 'window R runs; the same letter typed into a field does not', async () => {
  const before = await logCount('POST', '/api/simulate')
  await pressKey('r', 'KeyR', 82)
  await sleep(900)
  const afterRun = await logCount('POST', '/api/simulate')
  await tap(`document.querySelector('.rail__b[aria-label="Settings"]')`)
  const focused = await evalIn(
    `(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); if (!el) return false; el.focus(); return document.activeElement === el })()`,
  )
  await pressKey('r', 'KeyR', 82)
  await sleep(700)
  const afterType = await logCount('POST', '/api/simulate')
  return {
    ok: afterRun > before && focused && afterType === afterRun,
    detail: `window R ${before}->${afterRun}, in-field R ->${afterType} (focused=${focused})`,
  }
})

await step('overlays', 'the header popovers open as overlays and close again (toggle for the queue, Escape for the menu)', async () => {
  // The R step's verdict toast sits over the header's queue button — drain toasts before clicking.
  await until(`document.querySelectorAll('.q-notification').length === 0`, 10000)
  // A run opens the queue itself (start() sets queueOpen), so the popover may already be open here.
  // Normalise to closed first, otherwise the next honest click is a close, not an open.
  if ((await evalIn(`document.querySelector('button[aria-label="Run queue"]').getAttribute('aria-expanded')`)) === 'true') {
    await tap(`document.querySelector('button[aria-label="Run queue"]')`)
    await sleep(300)
  }
  const queue = await tap(`document.querySelector('button[aria-label="Run queue"]')`)
  const expanded = await until(`document.querySelector('button[aria-label="Run queue"]').getAttribute('aria-expanded') === 'true'`, 3000)
  // The queue popover answers its own toggle button, not Escape (only the panes' surfaces bind
  // Escape); the q-menu below is dismissed by Quasar's own Escape handling.
  const untoggled = await tap(`document.querySelector('button[aria-label="Run queue"]')`)
  const queueClosed = await until(`document.querySelector('button[aria-label="Run queue"]').getAttribute('aria-expanded') !== 'true'`, 2000)
  // Normalise the menu closed too — a menu left over from an earlier dismissal would fake the open
  // read as instant success.
  if ((await count('.q-menu')) > 0) {
    await pressKey('Escape', 'Escape', 27)
    await until(`!document.querySelector('.q-menu')`, 2000)
  }
  const help = await tap(`document.querySelector('button[aria-label="Keyboard shortcuts"]')`)
  const menuOpen = await until(`!!document.querySelector('.q-menu')`, 3000)
  const text = await evalIn(`[...document.querySelectorAll('.q-menu')].map((m) => m.innerText).join(' | ').replace(/\\s+/g, ' ').trim().slice(0, 120)`)
  await pressKey('Escape', 'Escape', 27)
  // The menu dismisses through a leave transition; a single check at a fixed delay can land inside
  // it and read as still open, so poll for the menu to be gone.
  const closed = await until(`!document.querySelector('.q-menu')`, 2000)
  return {
    ok: queue.ok && expanded && untoggled.ok && queueClosed && help.ok && menuOpen && /\bR\b/.test(text) && closed,
    detail: `queue tap=${queue.ok ? 'ok' : queue.why} open=${expanded} untoggle=${untoggled.ok ? 'ok' : untoggled.why} closed=${queueClosed} | help=${help.ok ? 'ok' : help.why} menu=${menuOpen} closed=${closed} text="${text}"`,
  }
})

await step('500 handling', 'a failing run shows the backend message and leaves the shell standing', async () => {
  await scenario('fail', '/api/simulate')
  // Notifications from earlier steps auto-dismiss; waiting for an empty stage is what makes the one
  // read below the answer to THIS run rather than a leftover.
  await until(`document.querySelectorAll('.q-notification').length === 0`, 8000)
  const before = await logCount('POST', '/api/simulate')
  await pressKey('r', 'KeyR', 82)
  const notified = await until(`document.querySelectorAll('.q-notification').length > 0`, 6000)
  const after = await logCount('POST', '/api/simulate')
  const notify = (await evalIn(`[...document.querySelectorAll('.q-notification')].map((n) => n.innerText.replace(/\\s+/g, ' ')).join(' | ')`)) ?? ''
  const alive = await shellAlive()
  const errs = await pageErrors()
  await scenario('fail', 'none')
  return {
    ok: after > before && notified && /status 500/.test(notify) && alive && errs.length === 0,
    detail: `simulated ${before}->${after} notify="${notify}" shell=${alive} pageErrors=${errs.length}`,
  }
})

await step('traces failure', 'a failed /api/traces reads as an honest empty, not a broken table', async () => {
  await scenario('fail', '/api/traces')
  // The run list is read when a pack opens, so opening one against a failing /api/traces is exactly
  // the case where the rail must say "no runs" instead of showing rows it never received.
  await go('/')
  await until(`!!document.querySelector('[data-test="welcome-screen"]')`, 30000)
  const opened = await openCodingPack()
  const failed = (await mockLog()).log.filter((e) => e.method === 'GET' && e.path.startsWith('/api/traces')).length
  await tap(RUNS_RAIL)
  const rows = await count('.hist')
  const note = (await evalIn(`[...document.querySelectorAll('.panel__b .note, .panel__b')].map((e) => e.innerText.replace(/\\s+/g,' ')).join(' ').slice(0, 90)`)) ?? ''
  await go('/traces')
  const paneEmpty = await until(`!!document.querySelector('[data-test="traces-empty"]')`, 4000)
  const paneRows = await evalIn(`document.querySelectorAll('.q-table tbody tr').length`)
  const alive = await shellAlive()
  const errs = await pageErrors()
  await scenario('fail', 'none')
  return {
    ok: opened.ok && failed > 0 && rows === 0 && /No runs yet/.test(note) && paneEmpty && paneRows === 0 && alive && errs.length === 0,
    detail: `${opened.detail} traces calls=${failed} runs rows=${rows} note="${note}" pane empty=${paneEmpty} rows=${paneRows} shell=${alive} pageErrors=${errs.length}`,
  }
})

await step('refusal', 'a 200 carrying ok:false changes no prices and shows the backend reason', async () => {
  await go('/')
  // The settings rail lives on the canvas, and a fresh boot lands on the welcome screen, so the
  // pack is opened through the door before the rail can be reached.
  await until(`!!document.querySelector('[data-test="welcome-screen"]')`, 30000)
  const opened = await openCodingPack()
  await scenario('refuse', '/api/cost-settings')
  await tap(`document.querySelector('.rail__b[aria-label="Settings"]')`)
  // Same late-draft race as the price-save step: let the rail's own GET land before typing.
  const railGet = await logCount('GET', '/api/cost-settings')
  await waitLog('GET', '/api/cost-settings', railGet, 4000)
  const box = await until(`!!document.querySelector(${JSON.stringify(PRICE_BOX)})`, 4000)
  const typed = await typeInto(PRICE_BOX, '0.05')
  const save = await tap(`[...document.querySelectorAll('button')].find((b) => /Save prices/.test(b.textContent))`)
  // The refusal keeps the old prices; poll until the box has read the echo back and the backend
  // still answers 0.02, rather than reading each at one instant after a fixed sleep.
  const heldOk = await waitHeld(0.02, 4000)
  // A refusal leaves the draft on screen as typed (it is the user's text, and the price did not
  // change); the proof it was not stored is that reopening the rail reseeds the box from the
  // backend's answer. Close the rail, open it again, wait for its GET, expect 0.02.
  await tap(`document.querySelector('.rail__b[aria-label="Settings"]')`)
  await sleep(300)
  await tap(`document.querySelector('.rail__b[aria-label="Settings"]')`)
  const reopenGet = await logCount('GET', '/api/cost-settings')
  await waitLog('GET', '/api/cost-settings', reopenGet, 4000)
  const reseeded = await until(`(() => { const el = document.querySelector(${JSON.stringify(PRICE_BOX)}); return !!el && el.value === '0.02' })()`, 3000)
  const state = await mockState()
  const note = await evalIn(
    `[...document.querySelectorAll('.panel__b, .q-notification, .note')].map((e) => e.innerText).join(' ').replace(/\\s+/g, ' ')`,
  )
  await scenario('refuse', 'none')
  return {
    ok: opened.ok && box && typed.ok && save.ok && heldOk && reseeded && state.prices['Qwen-instruct'] === 0.02 && /non-negative price/.test(note),
    detail: `${opened.detail} typed ${typed.now} save=${save.ok} backend still ${state.prices['Qwen-instruct']} reseeded=${reseeded} held=${heldOk} reason seen=${/non-negative price/.test(note)}`,
  }
})

const failed = results.filter((r) => !r.ok)
console.log('')
if (!failed.length) console.log(`PASS — ${results.length} journey steps clean against ${BASE}`)
else {
  console.log(`FAIL — ${failed.length} of ${results.length} journey steps failed:`)
  for (const f of failed) console.log(`  - ${f.name}: ${f.expect}`)
}
if (!process.env.KEEP) stopChildren()
else console.log(`backend left running on ${BASE} (kill pid ${mock.pid} when done)`)
process.exit(failed.length ? 1 : 0)
