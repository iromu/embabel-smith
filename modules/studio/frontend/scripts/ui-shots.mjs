#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
import { spawn } from 'node:child_process'
import net from 'node:net'
import { mkdirSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { resolve } from 'node:path'

const CHROME = process.env.CHROME_BIN ?? '/usr/bin/google-chrome-stable'
const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const BASE = opt('base', 'http://localhost:5173')
const OUT = args.includes('--out') ? resolve(opt('out', '.')) : fileURLToPath(new URL('../../../../docs/studio-ui', import.meta.url))
const LABEL = opt('label', new Date().toISOString().slice(0, 10))
const W = Number(opt('width', 1600))
const H = Number(opt('height', 1000))

// The shell's own chrome every route must carry — App.vue's workspace frame with its head and foot.
// The rail is canvas-view markup (v-if state.view === 'canvas'), so it is not expected here.
const SHELL_CHROME = ['.frame', '.shell__head', '.shell__foot']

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

const dir = `${OUT}/${LABEL}`
mkdirSync(dir, { recursive: true })

const port = await freePort()
const profile = `/tmp/ui-shots-${process.pid}`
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
const console_ = []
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
  if (msg.method === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(msg.params.type)) {
    console_.push(`[${msg.params.type}] ` + msg.params.args.map((a) => a.value ?? a.description ?? a.unserializableValue ?? '').join(' '))
  }
  if (msg.method === 'Runtime.exceptionThrown') {
    console_.push('[exception] ' + (msg.params.exceptionDetails?.exception?.description ?? msg.params.exceptionDetails?.text))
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
await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 1, mobile: false })

async function goto(url) {
  await send('Page.navigate', { url })
  await sleep(2600)
}

const missingChrome = []

async function shot(name) {
  const slug = name.replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '').toLowerCase() || 'root'
  const file = `${dir}/${slug}.png`
  const { data } = await send('Page.captureScreenshot', { format: 'png' })
  writeFileSync(file, Buffer.from(data, 'base64'))
  const box = await evalJs(`(() => {
    const r = (s) => { const e = document.querySelector(s); if (!e) return null; const b = e.getBoundingClientRect(); return [Math.round(b.x), Math.round(b.y), Math.round(b.width), Math.round(b.height)].join('x') }
    const missing = ${JSON.stringify(SHELL_CHROME)}.filter((s) => !document.querySelector(s))
    return JSON.stringify({ nodes: document.querySelectorAll('.vue-flow__node').length, edges: document.querySelectorAll('.vue-flow__edge').length, nav: r('.rail'), head: r('.shell__head'), foot: r('.shell__foot'), toolbar: r('.filetools'), docScroll: document.scrollingElement.scrollHeight - innerHeight, missing })
  })()`)
  const report = JSON.parse(box ?? '{}')
  if (report.missing?.length) missingChrome.push(`${slug}: ${report.missing.join(', ')}`)
  console.log(`shot ${slug.padEnd(22)} -> ${file.replace(process.cwd() + '/', '')}  ${box}`)
  return slug
}

// The router table is the enumeration of what a user can reach: the shell renders no nav links, so
// scraping the DOM finds nothing on the welcome screen and the run would silently capture one route.
// The app mounts at #app with the router installed, so the table is there whenever the shell mounted.
await goto(BASE)
const routerRoutes = await evalJs(`(() => {
  const app = document.querySelector('#app')?.__vue_app__
  const router = app?.config?.globalProperties?.$router
  return router ? JSON.stringify(router.getRoutes().map(r => r.path)) : null
})()`)

if (!routerRoutes) {
  console.error('route discovery failed: #app carries no Vue router — the shell did not mount')
  writeFileSync(`${dir}/console.json`, JSON.stringify([...new Set(console_)], null, 2))
  stop()
  process.exit(1)
}

const routes = [...new Set(JSON.parse(routerRoutes))].filter((r) => r.startsWith('/'))
if (!routes.length) {
  console.error('route discovery failed: the router table holds no routes')
  writeFileSync(`${dir}/console.json`, JSON.stringify([...new Set(console_)], null, 2))
  stop()
  process.exit(1)
}

const taken = []
const missed = []
for (const route of routes) {
  try {
    await goto(`${BASE}${route}`)
    taken.push(await shot(route === '/' ? 'root' : route))
  } catch (e) {
    missed.push(route)
    console.log(`shot ${route.padEnd(22)} -> FAILED ${String(e).slice(0, 120)}`)
  }
}

writeFileSync(`${dir}/console.json`, JSON.stringify([...new Set(console_)], null, 2))
const bad = console_.filter((l) => l.startsWith('[error]') || l.startsWith('[exception]'))
console.log(`\n${taken.length} shot(s) in ${dir}`)
if (missed.length) console.log(`incomplete captures:\n${missed.map((r) => `  - ${r} not captured`).join('\n')}`)
if (missingChrome.length) console.log(`missing chrome:\n${missingChrome.map((m) => `  - ${m}`).join('\n')}`)
console.log(bad.length ? `console errors:\n${[...new Set(bad)].join('\n')}` : 'console clean')
stop()
process.exit(bad.length || missed.length || missingChrome.length ? 1 : 0)
