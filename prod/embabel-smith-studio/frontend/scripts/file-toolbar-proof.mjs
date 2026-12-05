#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Proves the header file toolbar against the running studio, in a real browser, over the DevTools
 * Protocol. Vitest on jsdom has no layout engine and no download manager, so everything decided here
 * is something jsdom cannot decide: that the cluster sits inside a 46px header rather than floating,
 * that Open lists the packs the database really holds, that Export produces a real zip on disk, that
 * Save is a real POST with a notification behind it.
 *
 *   CHROME_BIN=/usr/bin/google-chrome-stable node scripts/file-toolbar-proof.mjs \
 *     [--base http://localhost:5173] [--route /] [--downloads /tmp/dir]
 *
 * The native folder picker cannot be driven headlessly, so the import half is proven one step short
 * of the picker: the input is there with `webkitdirectory`, and handing it the files the picker would
 * hand it makes it post the body the upload endpoint expects. The picker itself stays unproven, and
 * the last line says so.
 */
import { spawn } from 'node:child_process'
import net from 'node:net'
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

const CHROME = process.env.CHROME_BIN ?? process.env.CHROME ?? '/usr/bin/google-chrome-stable'
const argv = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = argv.indexOf(`--${name}`)
  return i >= 0 && argv[i + 1] ? argv[i + 1] : fallback
}
const BASE = (opt('base', 'http://localhost:5173')).replace(/\/$/, '')
const ROUTE = opt('route', '/')
const DOWNLOADS = resolve(opt('downloads', join(tmpdir(), `file-toolbar-downloads-${process.pid}`)))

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

function skipAndExit(reason) {
  console.log(`skipped: ${reason}`)
  process.exit(2)
}

const LABELS = {
  import: 'Import agents from this computer',
  open: 'Open a pack from the database',
  save: 'Save the loaded pack to the database',
  export: 'Export the loaded pack as a zip',
}

// Reads the frame's geometry and where each file button sits relative to the header. One string,
// evaluated in the page: getBoundingClientRect is viewport-relative, as the contract measures it.
const GEOMETRY = `(() => {
  const box = (el) => { if (!el) return null; const b = el.getBoundingClientRect(); return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width), h: Math.round(b.height) } }
  const head = document.querySelector('.shell__head')
  const foot = document.querySelector('.shell__foot')
  const out = {
    head: box(head), foot: box(foot), innerHeight: window.innerHeight,
    rail: !!document.querySelector('.rail'),
    nodes: document.querySelectorAll('.vue-flow__node').length,
    docScroll: Math.max(0, (document.scrollingElement || document.documentElement).scrollHeight - window.innerHeight),
    buttons: {}, floating: [],
  }
  const ACTIONS = ${JSON.stringify(Object.entries(LABELS))}
  for (const [name, label] of ACTIONS) {
    const el = document.querySelector('button[aria-label="' + label + '"]')
    if (!el) { out.buttons[name] = null; continue }
    out.buttons[name] = box(el)
    // In the header means the button's box is inside the header's box, not merely near it.
    if (!head || !el.closest('.shell__head')) out.floating.push(name)
  }
  // The hidden folder input the picker needs: present, and marked as a directory picker.
  const input = document.querySelector('input[type="file"]')
  out.input = input ? { directory: input.webkitdirectory === true, multiple: input.multiple, w: Math.round(input.getBoundingClientRect().width), h: Math.round(input.getBoundingClientRect().height) } : null
  return out
})()`

async function main() {
  if (!existsSync(CHROME)) skipAndExit(`Chrome binary not found at ${CHROME} (set CHROME_BIN=...)`)
  try {
    await fetch(BASE, { method: 'GET' })
  } catch (e) {
    skipAndExit(`target ${BASE} unreachable (${e.message})`)
  }

  rmSync(DOWNLOADS, { recursive: true, force: true })
  mkdirSync(DOWNLOADS, { recursive: true })

  console.log(`file toolbar proof @ ${BASE}${ROUTE}  downloads -> ${DOWNLOADS}`)

  const port = await freePort()
  const profile = `/tmp/file-toolbar-${process.pid}`
  const proc = spawn(CHROME, ['--headless=new', '--disable-gpu', '--no-sandbox', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, 'about:blank'], { stdio: 'ignore' })
  const stop = () => {
    try {
      proc.kill('SIGKILL')
    } catch {
      /* already gone */
    }
    spawn('pkill', ['-f', profile], { stdio: 'ignore' })
  }
  for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
    process.on(sig, () => {
      stop()
      process.exit(130)
    })
  }
  process.on('exit', stop)
  process.on('uncaughtException', (e) => {
    console.error(String(e && e.stack ? e.stack : e))
    stop()
    process.exit(1)
  })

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
  await new Promise((res, rej) => {
    ws.addEventListener('open', res, { once: true })
    ws.addEventListener('error', () => rej(new Error('WebSocket connect failed')), { once: true })
  })
  let seq = 1
  const pending = new Map()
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
      msg.error ? rej(new Error(`${msg.method}: ${msg.error.message}`)) : res(msg.result)
    }
  })
  const send = (method, params = {}) =>
    new Promise((res, rej) => {
      const id = seq++
      pending.set(id, { res, rej })
      ws.send(JSON.stringify({ id, method, params }))
    })
  const evalJs = async (expression) => {
    const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })
    if (r.exceptionDetails) throw new Error(`page threw: ${r.exceptionDetails.exception?.description ?? r.exceptionDetails.text} :: ${expression.slice(0, 80)}`)
    return r.result?.value
  }
  const click = (label) =>
    evalJs(`(() => { const b = document.querySelector('button[aria-label="${label}"]'); if (!b) return 'missing'; b.click(); return 'clicked' })()`)
  const notes = () =>
    evalJs(`[...document.querySelectorAll('.q-notification')].map(n => n.textContent.trim()).join(' | ')`)

  await send('Page.enable')
  await send('Runtime.enable')
  await send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: DOWNLOADS, events: 'enabled' })
  await send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false })

  const fails = []
  const check = (name, ok, detail) => {
    console.log(`${ok ? 'ok  ' : 'FAIL'}  ${name.padEnd(46)} ${detail}`)
    if (!ok) fails.push(`${name}: ${detail}`)
  }

  await send('Page.navigate', { url: `${BASE}${ROUTE}` })
  for (let i = 0; i < 60; i++) {
    if ((await evalJs('document.readyState')) === 'complete') break
    await sleep(150)
  }
  await sleep(1800)

  // Capture what the page asks the backend for, from inside the page, without changing how it asks.
  await evalJs(`window.__posts = []; (() => {
    const real = window.fetch
    window.fetch = (input, init) => {
      try {
        const url = typeof input === 'string' ? input : input.url
        const method = (init && init.method) || (input && input.method) || 'GET'
        if (String(method).toUpperCase() !== 'GET') {
          const rec = { url, method: String(method).toUpperCase(), body: null }
          if (init && init.body instanceof FormData) {
            rec.body = { files: init.body.getAll('files').map(f => f.name), prefix: init.body.get('prefix') }
          }
          window.__posts.push(rec)
        }
      } catch (e) { /* the probe never outlives the page's own failure */ }
      return real(input, init)
    }
  })()`)

  // 1. The frame the layout contract judges, and where the cluster sits inside it.
  const geo = await evalJs(GEOMETRY)
  console.log(`\ngeometry  head ${geo.head.h}@y${geo.head.y}  foot ${geo.foot.h}@y${geo.foot.y} (pinned ${Math.abs(geo.foot.y + geo.foot.h - geo.innerHeight) <= 2})  rail ${geo.rail}  nodes ${geo.nodes}  docScroll ${geo.docScroll}`)
  check('header still 46px at the top', geo.head.h === 46 && geo.head.y === 0, `head ${geo.head.h}px @y${geo.head.y}`)
  check('status bar pinned to the window bottom', Math.abs(geo.foot.y + geo.foot.h - geo.innerHeight) <= 2, `foot ${geo.foot.h}px @y${geo.foot.y}, window ${geo.innerHeight}`)
  check('all four actions rendered', Object.values(geo.buttons).every(Boolean), Object.entries(geo.buttons).map(([k, v]) => `${k}=${v ? `${v.x},${v.y} ${v.w}x${v.h}` : 'absent'}`).join('  '))
  check('every button sits inside the header box', geo.floating.length === 0 && Object.values(geo.buttons).every((b) => b && b.y >= geo.head.y && b.y + b.h <= geo.head.y + geo.head.h), geo.floating.length ? `outside: ${geo.floating.join(',')}` : 'cluster is the header’s own child')

  // 2. Save: a real POST, and a notification that says what happened.
  await click(LABELS.save)
  await sleep(1500)
  const savedPosts = await evalJs(`window.__posts.filter(p => p.url.includes('/api/store/packs'))`)
  const saveNote = await notes()
  check('Save posts to the store', (savedPosts || []).some((p) => p.method === 'POST' && /\/api\/store\/packs$/.test(p.url)), JSON.stringify(savedPosts))
  check('Save says so out loud', /Saved|refused|failed/i.test(saveNote), saveNote || 'no notification')

  // 3. Export: a zip that really lands on disk.
  const before = readdirSync(DOWNLOADS)
  await click(LABELS.export)
  let landed = null
  for (let i = 0; i < 40 && !landed; i++) {
    await sleep(250)
    landed = readdirSync(DOWNLOADS).find((f) => !before.includes(f)) ?? null
  }
  const bytes = landed ? readFileSync(join(DOWNLOADS, landed)).subarray(0, 2).toString('latin1') : ''
  check('Export downloads a zip', !!landed && bytes === 'PK', landed ? `${landed} (${readFileSync(join(DOWNLOADS, landed)).length} bytes, magic ${JSON.stringify(bytes)})` : 'nothing landed in the download dir')
  check('Export reports the file', /zip|failed/i.test(await notes()), await notes())

  // 4. Open: the packs the database really holds, read from the endpoint the menu itself uses.
  const real = await evalJs(`fetch('/api/store/packs').then(r => r.json()).then(p => p.map(x => x.name))`)
  await click(LABELS.open)
  await sleep(900)
  const listed = await evalJs(`[...document.querySelectorAll('.q-menu .q-item__label')].map(n => n.textContent.trim())`)
  const hit = (real || []).filter((n) => listed.includes(n))
  check('Open lists the stored packs', hit.length > 0, `${hit.length}/${(real || []).length} of the real list rendered: ${hit.slice(0, 4).join(', ')}${hit.length > 4 ? '…' : ''}`)
  await evalJs(`document.documentElement.dispatchEvent(new MouseEvent('mousedown', { bubbles: true })) && true`)
  await sleep(400)

  // 5. Import wiring, one step short of the native picker: the input is a directory picker, and the
  // files a folder pick hands over become the body the upload endpoint is specified to take.
  check('the folder input is wired', !!geo.input && geo.input.directory && geo.input.multiple && geo.input.w === 0 && geo.input.h === 0, JSON.stringify(geo.input))
  await evalJs(`(() => {
    const input = document.querySelector('input[type="file"]')
    const mk = (path) => { const f = new File(['x: 1\\n'], path.split('/').pop(), { type: 'text/yaml' }); Object.defineProperty(f, 'webkitRelativePath', { value: path }); return f }
    const files = [mk('ui-verify-pack/manifest.yml'), mk('ui-verify-pack/steps/insight.yml')]
    Object.defineProperty(input, 'files', { get: () => files, configurable: true })
    input.dispatchEvent(new Event('change', { bubbles: true }))
    return true
  })()`)
  await sleep(1500)
  const upload = (await evalJs(`window.__posts.find(p => p.url.includes('/api/store/packs/upload'))`)) ?? null
  const want = ['ui-verify-pack/manifest.yml', 'ui-verify-pack/steps/insight.yml']
  check('Import posts the picked folder to the upload endpoint', !!upload && upload.method === 'POST', JSON.stringify(upload))
  check('each part is named by its path inside the folder', !!upload?.body && JSON.stringify(upload.body.files) === JSON.stringify(want), JSON.stringify(upload?.body?.files))
  check('the folder itself travels as prefix', upload?.body?.prefix === 'ui-verify-pack', `prefix=${JSON.stringify(upload?.body?.prefix)}`)
  check('Import reports what the backend answered', /import|found|failed|loaded/i.test(await notes()), await notes())

  console.log('')
  if (fails.length) {
    console.log(`FAIL — ${fails.length} check(s):`)
    for (const line of fails) console.log(`  - ${line}`)
  } else {
    console.log(`PASS — the toolbar is in the header and all four actions reach the backend`)
  }
  console.log('unproven here: the operating system’s folder picker itself cannot be driven headlessly.')
  stop()
  process.exit(fails.length ? 1 : 0)
}

main().catch((e) => {
  console.error(`error: ${e && e.message ? e : e}`)
  process.exit(1)
})
