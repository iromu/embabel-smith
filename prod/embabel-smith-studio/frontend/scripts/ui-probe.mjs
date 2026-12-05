#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Drives one interaction on a running studio page and reports where the result landed, so a canvas
 * behaviour can be judged by looking at it: which element appears, and whether it floats over the
 * canvas or pushes the page down. The screenshot harness walks routes; this one clicks inside a
 * route, which is the part that used to be verified by reading the diff.
 *
 *   CHROME_BIN=/usr/bin/google-chrome-stable node scripts/ui-probe.mjs \
 *     [--base http://localhost:5173] [--route /process] [--click .vue-flow__node] \
 *     [--panel '[data-test="pw-inspector"]'] [--out /tmp/probe] [--label click]
 *
 * Prints the panel box relative to the canvas it should sit inside and exits non-zero if the panel
 * is missing, lands outside the canvas, or grows the document — the three ways "a panel over the
 * canvas" regresses into "a form under it".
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
const BASE = opt('base', 'http://localhost:5173')
const ROUTE = opt('route', '/process')
const CLICK = opt('click', '.vue-flow__node')
const PANEL = opt('panel', '[data-test="pw-inspector"]')
const OUT = resolve(opt('out', '/tmp/ui-probe'))
const LABEL = opt('label', 'probe')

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

mkdirSync(`${OUT}/${LABEL}`, { recursive: true })

const port = await freePort()
const profile = `/tmp/ui-probe-${process.pid}`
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
const W = Number(opt('width', 1600))
const H = Number(opt('height', 1000))
await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 1, mobile: false })

const geom = () =>
  evalJs(`(() => {
    const box = (s) => { const e = document.querySelector(s); if (!e) return null; const b = e.getBoundingClientRect(); return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width), h: Math.round(b.height) } }
    return JSON.stringify({
      panel: box(${JSON.stringify(PANEL)}),
      canvas: box('[data-test="pw-canvas"]') || box('.pw-canvas') || box('.compose-canvas') || box('.vue-flow'),
      docScroll: document.scrollingElement.scrollHeight - innerHeight,
      nodes: document.querySelectorAll('.vue-flow__node').length,
    })
  })()`)

const shoot = async (name) => {
  const { data } = await send('Page.captureScreenshot', { format: 'png' })
  const file = `${OUT}/${LABEL}/${name}.png`
  writeFileSync(file, Buffer.from(data, 'base64'))
  return file
}

await send('Page.navigate', { url: BASE + ROUTE })
await sleep(2800)
const before = JSON.parse(await geom())
const beforeFile = await shoot('before')

const clicked = await evalJs(`(() => {
  const el = document.querySelector(${JSON.stringify(CLICK)})
  if (!el) return 'no-target'
  const b = el.getBoundingClientRect()
  // A real pointer event at the node's centre: Vue Flow's own listeners decide whether that is a
  // node click, so dispatching a synthetic event on the element would prove less than this does.
  const opts = { bubbles: true, cancelable: true, clientX: b.x + b.width / 2, clientY: b.y + b.height / 2, button: 0 }
  el.dispatchEvent(new PointerEvent('pointerdown', opts))
  el.dispatchEvent(new PointerEvent('pointerup', opts))
  el.dispatchEvent(new MouseEvent('click', opts))
  return 'clicked'
})()`)
await sleep(1200)
const after = JSON.parse(await geom())
const afterFile = await shoot('after')

const fails = []
if (clicked === 'no-target') fails.push(`no element matched ${CLICK} (${before.nodes} nodes on the canvas)`)
else if (!after.panel) fails.push(`clicking ${CLICK} did not open ${PANEL}`)
else {
  if (!after.canvas) fails.push('canvas box not found — cannot prove the panel floats over it')
  else {
    const inside =
      after.panel.x >= after.canvas.x - 2 &&
      after.panel.y >= after.canvas.y - 2 &&
      after.panel.x + after.panel.w <= after.canvas.x + after.canvas.w + 2 &&
      after.panel.y + after.panel.h <= after.canvas.y + after.canvas.h
    const overlaps = after.panel.x < after.canvas.x + after.canvas.w && after.panel.y < after.canvas.y + after.canvas.h
    if (!overlaps) fails.push('panel is not over the canvas at all')
    else if (!inside) fails.push('panel overflows the canvas box')
  }
  if (after.docScroll > before.docScroll + 1) fails.push(`document grew ${after.docScroll - before.docScroll}px — the page moved, not a floating panel`)
}

const line = (b) => (b.panel ? `panel ${b.panel.x}x${b.panel.y}+${b.panel.w}x${b.panel.h}` : 'panel none') + ` | canvas ${b.canvas ? `${b.canvas.x}x${b.canvas.y}+${b.canvas.w}x${b.canvas.h}` : 'none'} | docScroll ${b.docScroll} | nodes ${b.nodes}`
console.log(`route ${ROUTE}  ${line(before)}`)
console.log(`${clicked.padEnd(7)}    ${line(after)}`)
console.log(`shots  ${beforeFile}\n       ${afterFile}`)
problems.forEach((p) => console.log('  ' + p))
fails.forEach((f) => console.log('FAIL  ' + f))
process.exit(fails.length || problems.length ? 1 : 0)
