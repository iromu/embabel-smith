#!/usr/bin/env node
//
// Screenshots the POC's A2UI surfaces in a real browser, so the generated UI can be judged by
// eye rather than by reading the wire messages. The jsdom tests prove each surface renders; this
// records what it looks like — the evidence the POC's verdict is judged against.
//
//   node scripts/shoot.mjs [--out <dir>] [--width <px>] [--height <px>]
//
// It bundles the pinned official renderer with esbuild, renders every emitted fixture in
// target/a2ui/ through it in a headless Chrome page, and writes one PNG per fixture. A page that
// throws or renders nothing exits non-zero, because a blank screenshot is not evidence.
//
// The fixtures are written by the Java tests (target/a2ui/), so run the Maven build first.
import { build } from 'esbuild'
import { spawn } from 'node:child_process'
import net from 'node:net'
import { mkdirSync, writeFileSync, readFileSync, readdirSync, existsSync } from 'node:fs'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { resolve, join } from 'node:path'

const CHROME = process.env.CHROME_BIN ?? '/usr/bin/google-chrome-stable'
const here = fileURLToPath(new URL('.', import.meta.url))
const frontend = resolve(here, '..')
const fixturesDir = resolve(frontend, '..', 'target', 'a2ui')
const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const OUT = resolve(opt('out', join(frontend, 'shots')))
const W = Number(opt('width', 800))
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

if (!existsSync(fixturesDir)) {
  console.error(`no fixtures at ${fixturesDir} — run the Maven build first; it writes target/a2ui/`)
  process.exit(2)
}

// 1. Bundle the pinned renderer. The entry exposes renderA2ui, which processes a message array
// and mounts the surface, settling the whole Lit tree before it resolves — the same settle the
// jsdom harness uses.
//
// Two wirings the catalog expects and does not do itself:
//   - Text renders through Markdown, so the host must inject a renderer or every string falls
//     back to a plain span carrying .no-markdown-renderer.
//   - The components render into Light DOM by design (createRenderRoot returns this), so their
//     CSS is adopted into the enclosing Document rather than a shadow root. Nothing to wire here,
//     but it means page CSS lands on the same elements as component CSS.
const entry = `
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog, setMarkdownRenderer } from '@a2ui/web_core/catalogs/basic/v1'
import { renderMarkdown } from '@a2ui/markdown-it'
import '@a2ui/lit'
setMarkdownRenderer(renderMarkdown)
const settle = async (node) => {
  if (node && node.updateComplete) { await node.updateComplete }
  if (node && node.shadowRoot) { await settle(node.shadowRoot) }
  if (node && node.childNodes) { for (const c of Array.from(node.childNodes)) { await settle(c) } }
}
window.renderA2ui = async (container, messages) => {
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const surfaceId = messages[0].createSurface.surfaceId
  const el = document.createElement('a2ui-surface')
  container.appendChild(el)
  el.surface = processor.model.getSurface(surfaceId)
  await settle(el)
  // Markdown rendering is asynchronous, so settle again once the directive has resolved.
  await settle(el)
  window.__RENDERED = true
}
`
const bundle = await build({
  stdin: { contents: entry, resolveDir: frontend, loader: 'js', sourcefile: 'entry.js' },
  bundle: true,
  format: 'iife',
  target: 'chrome120',
  write: false,
})
const bundleJs = bundle.outputFiles[0].text

// 2. One page per fixture: the renderer bundle plus the emitted messages, inline.
mkdirSync(OUT, { recursive: true })
writeFileSync(join(OUT, 'bundle.js'), bundleJs)
const fixtures = readdirSync(fixturesDir)
  .filter((f) => f.endsWith('.json'))
  .map((f) => f.replace(/\.json$/, ''))
  .sort()
const pages = fixtures.map((name) => {
  const messages = readFileSync(join(fixturesDir, `${name}.json`), 'utf8')
  const html = `<!doctype html>
<html>
<head>
<meta charset="utf-8">
<title>${name}</title>
<style>
  /* The catalog's default sheet only defines variables and inherits the page's font stack, so a
     host that sets nothing renders Times New Roman. Set it here, as a real host app would. */
  :root { --a2ui-font-family-title: system-ui, sans-serif; }
  body { font-family: system-ui, sans-serif; margin: 0; padding: 20px; background: #f4f4f5; }
  .frame { max-width: 640px; margin: 0 auto; background: var(--a2ui-color-surface, #fff); color: var(--a2ui-color-on-background, #333); border: 1px solid #e4e4e7; border-radius: 10px; padding: 20px; box-shadow: 0 1px 4px rgba(0,0,0,.08); }
</style>
</head>
<body>
<div class="frame" id="root"></div>
<script>window.__MESSAGES = ${messages};</script>
<script src="bundle.js"></script>
<script>window.renderA2ui(document.getElementById('root'), window.__MESSAGES);</script>
</body>
</html>`
  const page = join(OUT, `${name}.html`)
  writeFileSync(page, html)
  return { name, url: pathToFileURL(page).href }
})

// 3. Headless Chrome over CDP: one page per fixture, screenshot once the surface settles.
const port = await freePort()
const profile = `/tmp/poc28-shots-${process.pid}-${Date.now()}`
const proc = spawn(
  CHROME,
  ['--headless=new', '--disable-gpu', '--no-sandbox', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, 'about:blank'],
  { stdio: 'ignore' },
)
const stop = () => {
  try {
    proc.kill('SIGKILL')
  } catch {
    /* already gone */
  }
}
process.on('exit', stop)
process.on('SIGINT', () => {
  stop()
  process.exit(130)
})
process.on('SIGTERM', () => {
  stop()
  process.exit(143)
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
await new Promise((r) => ws.addEventListener('open', r, { once: true }))
let seq = 1
const pending = new Map()
const pageErrors = []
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
  if (msg.method === 'Runtime.exceptionThrown') {
    pageErrors.push(msg.params.exceptionDetails?.exception?.description ?? msg.params.exceptionDetails?.text)
  }
})
const send = (method, params = {}) =>
  new Promise((res, rej) => {
    const id = seq++
    pending.set(id, { res, rej })
    ws.send(JSON.stringify({ id, method, params }))
  })
const evalJs = async (expression) =>
  (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result?.value

await send('Page.enable')
await send('Runtime.enable')
await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 1, mobile: false })

// A surface can be present and still unstyled: the components render into Light DOM, so if the
// catalog's adopted sheet never lands they show as bare text. That is a harness failure, not a
// screenshot, so it is measured here rather than left for the eye to catch.
const PROBE_EXPR = `JSON.stringify((() => {
  const root = document.getElementById('root')
  const parts = root.querySelectorAll('a2ui-basic-column, a2ui-basic-row, a2ui-list, a2ui-basic-text, a2ui-basic-card, a2ui-basic-button, a2ui-basic-textfield')
  const column = root.querySelector('a2ui-basic-column')
  const cs = column ? getComputedStyle(column) : null
  return {
    textLength: (root.innerText || '').length,
    componentCount: parts.length,
    styled: !!(cs && cs.display === 'flex'),
    markdownFallback: !!root.querySelector('.no-markdown-renderer'),
  }
})())`

const shots = []
for (const { name, url } of pages) {
  await send('Page.navigate', { url })
  let rendered = false
  for (let i = 0; i < 60; i++) {
    if (await evalJs('window.__RENDERED === true')) {
      rendered = true
      break
    }
    await sleep(150)
  }
  await sleep(600)
  const { data } = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true })
  const file = join(OUT, `${name}.png`)
  writeFileSync(file, Buffer.from(data, 'base64'))
  const probe = JSON.parse(await evalJs(PROBE_EXPR))
  shots.push({ name, rendered, ...probe })
  console.log(`shot ${name.padEnd(24)} rendered=${rendered} text=${probe.textLength}ch ` +
    `components=${probe.componentCount} styled=${probe.styled} -> ${file}`)
}

stop()
if (pageErrors.length) console.log(`page errors:\n${[...new Set(pageErrors)].join('\n')}`)
const bad = shots.filter((s) => !s.rendered || s.textLength === 0 || s.componentCount === 0 || !s.styled || s.markdownFallback)
if (bad.length) {
  console.error(`\nBLANK, unrendered or unstyled: ${bad.map((b) => b.name).join(', ')}`)
  process.exit(1)
}
console.log(`\n${shots.length} screenshot(s) in ${OUT}`)
process.exit(0)
