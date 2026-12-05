#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Screenshots every route of the running studio at a fixed viewport, so a UI change can be judged
 * by looking at it rather than by reading the diff. It walks the app's own navigation, so a route
 * that only exists in the router and not in the nav still gets shot from the router table.
 *
 *   CHROME_BIN=/usr/bin/google-chrome-stable node scripts/ui-shots.mjs [--out docs/studio-ui] \
 *     [--base http://localhost:5173] [--label loop-1] [--view canvas|app]
 *
 * Writes <out>/<label>/<route-slug>.png plus a console.json of any errors, and prints one line per
 * shot. Exits non-zero if a page threw, because a screenshot of a broken page is not evidence.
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

async function shot(name) {
  const slug = name.replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '').toLowerCase() || 'root'
  const file = `${dir}/${slug}.png`
  const { data } = await send('Page.captureScreenshot', { format: 'png' })
  writeFileSync(file, Buffer.from(data, 'base64'))
  const box = await evalJs(`(() => {
    const r = (s) => { const e = document.querySelector(s); if (!e) return null; const b = e.getBoundingClientRect(); return [Math.round(b.x), Math.round(b.y), Math.round(b.width), Math.round(b.height)].join('x') }
    return JSON.stringify({ nodes: document.querySelectorAll('.vue-flow__node').length, edges: document.querySelectorAll('.vue-flow__edge').length, nav: r('.q-drawer'), head: r('.q-header'), foot: r('.q-footer'), toolbar: r('.q-toolbar'), docScroll: document.scrollingElement.scrollHeight - innerHeight })
  })()`)
  console.log(`shot ${slug.padEnd(22)} -> ${file.replace(process.cwd() + '/', '')}  ${box}`)
  return slug
}

// The nav is the source of truth for what a user can reach; the router table covers the rest.
await goto(BASE)
const navLinks = await evalJs(`JSON.stringify([...document.querySelectorAll('a[href^="#/"], a[href^="/"], .q-item')].map(a => a.getAttribute('href') || a.textContent.trim()).filter(Boolean))`)
const routerRoutes = await evalJs(`(() => {
  const app = document.querySelector('#q-app')?.__vue_app__
  const router = app?.config?.globalProperties?.$router
  return router ? JSON.stringify(router.getRoutes().map(r => r.path)) : null
})()`)

const routes = [
  ...new Set(
    [
      ...(navLinks ? JSON.parse(navLinks) : []),
      ...(routerRoutes ? JSON.parse(routerRoutes) : []),
    ]
      .map((r) => (r.startsWith('/') ? r : `/${r}`))
      .filter((r) => !r.startsWith('http')),
  ),
]

if (!routes.length) routes.push('/')
const taken = []
for (const route of routes) {
  const url = route.startsWith('http') ? route : `${BASE}${route}`
  try {
    await goto(url)
    taken.push(await shot(route === '/' ? 'root' : route))
  } catch (e) {
    console.log(`shot ${route.padEnd(22)} -> FAILED ${String(e).slice(0, 120)}`)
  }
}

writeFileSync(`${dir}/console.json`, JSON.stringify([...new Set(console_)], null, 2))
const bad = console_.filter((l) => l.startsWith('[error]') || l.startsWith('[exception]'))
console.log(`\n${taken.length} shot(s) in ${dir}`)
console.log(bad.length ? `console errors:\n${[...new Set(bad)].join('\n')}` : 'console clean')
stop()
process.exit(bad.length ? 1 : 0)
