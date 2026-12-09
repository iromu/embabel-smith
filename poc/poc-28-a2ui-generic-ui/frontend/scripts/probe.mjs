#!/usr/bin/env node
// Temporary diagnostic: which component stylesheets reached the document, and do their rules
// match the rendered elements?
import { build } from 'esbuild'
import { spawn } from 'node:child_process'
import net from 'node:net'
import { writeFileSync, readFileSync } from 'node:fs'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { resolve, join } from 'node:path'

const CHROME = process.env.CHROME_BIN ?? '/usr/bin/google-chrome-stable'
const here = fileURLToPath(new URL('.', import.meta.url))
const frontend = resolve(here, '..')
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
window.probe = async (container, messages) => {
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const surfaceId = messages[0].createSurface.surfaceId
  const el = document.createElement('a2ui-surface')
  container.appendChild(el)
  el.surface = processor.model.getSurface(surfaceId)
  await settle(el)
  await settle(el)

  const sheets = [...document.adoptedStyleSheets]
  const sheetInfo = sheets.map((s, i) => ({
    i,
    rules: s.cssRules.length,
    firstSelectors: [...s.cssRules].slice(0, 3).map((r) => r.selectorText || r.cssText.slice(0, 40)),
  }))

  // Which sheets contain a rule that matches a rendered column?
  const column = el.querySelector('a2ui-basic-column')
  const matching = []
  if (column) {
    sheets.forEach((s, i) => {
      let hits = 0
      for (const rule of s.cssRules) {
        if (rule.selectorText) {
          try { if (column.matches(rule.selectorText)) hits++ } catch { /* unmatchable */ }
        }
      }
      if (hits) matching.push({ sheet: i, hits })
    })
  }

  const cs = column ? getComputedStyle(column) : null
  return JSON.stringify({
    sheetCount: sheets.length,
    sheetInfo,
    matching,
    columnComputed: cs ? { display: cs.display, gap: cs.gap, padding: cs.padding } : null,
    columnRect: column ? (() => { const r = column.getBoundingClientRect(); return Math.round(r.width) + 'x' + Math.round(r.height) })() : null,
    bodyBg: getComputedStyle(document.body).backgroundColor,
  }, null, 1)
}
`
const bundle = await build({
  stdin: { contents: entry, resolveDir: frontend, loader: 'js', sourcefile: 'entry.js' },
  bundle: true, format: 'iife', target: 'chrome120', write: false,
})
const out = join(frontend, 'shots')
writeFileSync(join(out, 'probe-bundle.js'), bundle.outputFiles[0].text)
const messages = readFileSync(resolve(frontend, '..', 'target', 'a2ui', 'emitted-detail.json'), 'utf8')
const page = join(out, 'probe.html')
writeFileSync(page, `<!doctype html><html><head><meta charset="utf-8"><title>probe</title></head>
<body><div id="root"></div><script>window.__MESSAGES=${messages};</script>
<script src="probe-bundle.js"></script></body></html>`)

const port = await freePort()
const profile = `/tmp/poc28-probe-${process.pid}`
const proc = spawn(CHROME, ['--headless=new', '--disable-gpu', '--no-sandbox', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, 'about:blank'], { stdio: 'ignore' })
const stop = () => { try { proc.kill('SIGKILL') } catch { /* gone */ } }
process.on('exit', stop)
for (let i = 0; i < 120; i++) {
  try { if ((await fetch(`http://127.0.0.1:${port}/json/version`)).ok) break } catch { /* wait */ }
  await sleep(250)
}
const target = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' })).json()
const ws = new WebSocket(target.webSocketDebuggerUrl)
await new Promise((r) => ws.addEventListener('open', r, { once: true }))
let seq = 1
const pending = new Map()
const errors = []
ws.addEventListener('message', (ev) => {
  let msg
  try { msg = JSON.parse(ev.data) } catch { return }
  if (msg.id && pending.has(msg.id)) {
    const { res, rej } = pending.get(msg.id)
    pending.delete(msg.id)
    msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result)
  }
  if (msg.method === 'Runtime.exceptionThrown') {
    errors.push(msg.params.exceptionDetails?.exception?.description ?? msg.params.exceptionDetails?.text)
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
await send('Page.navigate', { url: pathToFileURL(page).href })
await sleep(1500)
console.log(await evalJs(`window.probe(document.getElementById('root'), window.__MESSAGES)`))
if (errors.length) console.log('PAGE ERRORS:\n' + [...new Set(errors)].join('\n'))
stop()
process.exit(0)
