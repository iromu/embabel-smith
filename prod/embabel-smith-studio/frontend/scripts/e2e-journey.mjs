#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * The studio click-through, end to end, with no Spring process, no database and no model endpoint.
 *
 *   node scripts/e2e-journey.mjs            # starts its own fixture backend on a free port
 *   KEEP=1 node scripts/e2e-journey.mjs     # leaves the backend up and prints its URL
 *   W=1600 H=1000 node scripts/e2e-journey.mjs
 *
 * Two children, both owned by this process and killed by pid: `mock-backend.mjs` (which answers every
 * /api call from test-fixtures/api and serves a built bundle from outside the checkout) and one
 * headless Chrome. Nothing here starts, restarts or stops the Vite dev server or a Spring Boot
 * server: the journey runs against a port nothing else holds, which is the only way it can be run
 * while someone else is working.
 *
 * The Chrome machinery — launch, CDP socket, viewport, evaluate — is layout-harness.mjs, the same
 * harness the layout scripts use. What this script adds is the interaction: clicks go through
 * Input.dispatchMouseEvent at the element's centre, so the browser's own hit testing decides whether
 * a control is reachable, and keys go through Input.dispatchKeyEvent, so the shell's window-level
 * shortcut sees a key the way a user produces one. A page-side `el.click()` would pass over a
 * control that is covered, and a dispatched KeyboardEvent would skip the guard the R shortcut is
 * there to prove.
 *
 * Each step says what it proved in network terms as well as on screen: the mock logs every call, so
 * "the dialog loaded the pack" is a GET that arrived after the click, not a canvas that was already
 * drawn by boot.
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

await go('/')
await step(
  'boot',
  'chrome renders and the boot calls arrive (status, models, packs, prices, stored pack, traces)',
  async () => {
    const framed = await until(`!!document.querySelector('.rail') && !!document.querySelector('.seg [role="tab"]')`, 15000)
    const errs = await pageErrors()
    const seen = {}
    for (const [method, pathStart] of [
      ['GET', '/api/status'],
      ['GET', '/api/sources'],
      ['GET', '/api/store/packs'],
      ['GET', '/api/cost-settings'],
      ['GET', '/api/store/packs/coding'],
      ['GET', '/api/traces'],
    ])
      seen[pathStart] = (await logCount(method, pathStart)) > 0
    const missing = Object.entries(seen)
      .filter(([, ok]) => !ok)
      .map(([p]) => p)
    return {
      ok: framed && missing.length === 0 && errs.length === 0,
      detail: `chrome=${framed} calls=${Object.values(seen).filter(Boolean).length}/6 pageErrors=${errs.length}${missing.length ? ` missing ${missing.join(',')}` : ''}${errs.length ? ` ${errs[0]}` : ''}`,
    }
  },
)

await step('db dialog', 'the header dialog lists stored packs and loading one draws the canvas', async () => {
  const before = await logCount('GET', '/api/store/packs/coding')
  const opened = await tap(`document.querySelector('button[aria-label="Open a pack from the database"]')`)
  if (!opened.ok) return { ok: false, detail: `dialog trigger ${opened.why}` }
  const menu = await until(`!!document.querySelector('.q-menu .q-item')`, 4000)
  const items = await count('.q-menu .q-item')
  const clicked = await tap(`[...document.querySelectorAll('.q-menu .q-item')].find((el) => el.textContent.includes('coding'))`)
  const drawn = await until(`document.querySelectorAll('.vue-flow__node').length > 0`, 6000)
  const after = await logCount('GET', '/api/store/packs/coding')
  const nodes = await count('.vue-flow__node')
  return {
    ok: menu && clicked.ok && drawn && nodes > 0 && after > before,
    detail: `menu=${menu} items=${items} clicked=${clicked.ok} nodes=${nodes} loads ${before}->${after}`,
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
  // The shell's own canvas surface: the static `data-test` attributes in the templates do not reach
  // the served DOM (verified: zero [data-test] elements on the built app), so the journey navigates
  // by the accessible names and classes the production bundle really carries.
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

await step('reprice reload', 'after a reload the run rows are priced from the backend, not the page', async () => {
  await go('/')
  await tap(RUNS_RAIL)
  const rows = await count('.hist')
  const first = (await txt('.hist')) ?? ''
  const second = (await evalIn(`(() => { const r = document.querySelectorAll('.hist')[1]; return r ? r.innerText.replace(/\\s+/g,' ').trim() : null })()`)) ?? ''
  return {
    ok: rows === 3 && first.includes('$0.060') && second.includes('$0.040'),
    detail: `rows=${rows} 3-step run "${first}" 2-step run "${second}" (3 and 2 steps at $0.020)`,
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
  // The queue popover is the shell's own floating surface (a v-if .float, not a q-menu); the
  // shortcuts menu is a real Quasar q-menu. Both are surfaces jsdom cannot lay out, which is why
  // they are checked here. Truth of open/close is the button's aria-expanded — the .float count is
  // secondary because the run-complete popover comes and goes on its own after a run.
  // The R step's run left a verdict toast in the top-right, exactly where the header's queue button
  // is; a click there would honestly report the toast as the cover, so let the toasts drain first.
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
  // The boot's own run list comes from /api/traces, so a failing one is exactly the case where the
  // rail must say "no runs" instead of showing rows it never received.
  await go('/')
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
    ok: failed > 0 && rows === 0 && /No runs yet/.test(note) && paneEmpty && paneRows === 0 && alive && errs.length === 0,
    detail: `traces calls=${failed} runs rows=${rows} note="${note}" pane empty=${paneEmpty} rows=${paneRows} shell=${alive} pageErrors=${errs.length}`,
  }
})

await step('refusal', 'a 200 carrying ok:false changes no prices and shows the backend reason', async () => {
  await go('/')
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
    ok: box && typed.ok && save.ok && heldOk && reseeded && state.prices['Qwen-instruct'] === 0.02 && /non-negative price/.test(note),
    detail: `typed ${typed.now} save=${save.ok} backend still ${state.prices['Qwen-instruct']} reseeded=${reseeded} held=${heldOk} reason seen=${/non-negative price/.test(note)}`,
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
