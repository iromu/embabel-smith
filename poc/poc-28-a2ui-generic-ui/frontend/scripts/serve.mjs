#!/usr/bin/env node
//
// Serves the POC's emitted A2UI surfaces as one browsable page, so a surface can be poked at in a
// real browser — typed into, clicked, resized — rather than only screenshotted. The screenshots
// are the record; this is the thing you can interact with.
//
//   node scripts/serve.mjs [--port <n>]
//
// It bundles the pinned official renderer once, then serves an index that mounts every fixture in
// target/a2ui/ side by side. Run the Maven build first: the fixtures come from there.
import { build } from 'esbuild'
import http from 'node:http'
import { readFileSync, readdirSync, existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { resolve, join } from 'node:path'

const here = fileURLToPath(new URL('.', import.meta.url))
const frontend = resolve(here, '..')
const fixturesDir = resolve(frontend, '..', 'target', 'a2ui')
const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const PORT = Number(opt('port', 4173))

if (!existsSync(fixturesDir)) {
  console.error(`no fixtures at ${fixturesDir} — run the Maven build first; it writes target/a2ui/`)
  process.exit(2)
}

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
  await settle(el)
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

const fixtures = readdirSync(fixturesDir)
  .filter((f) => f.endsWith('.json'))
  .map((f) => ({ name: f.replace(/\.json$/, ''), json: readFileSync(join(fixturesDir, f), 'utf8') }))
  .sort((a, b) => a.name.localeCompare(b.name))

const NOTE = {
  'emitted-detail': 'detail flow — goal, what was asked for, steps, output',
  'emitted-explainer': 'real pack: explainer (two steps)',
  'emitted-arithmetic': 'real pack: arithmetic (one step)',
  'emitted-list': 'list flow — rows bound to an items array',
  'emitted-form': 'interactive — type a topic, press Submit, watch the panel below change',
  'emitted-tier-block': 'refusal — trust tier block reason',
  'emitted-lifecycle-block': 'refusal — lifecycle block reason',
  'follow-up-detail': 'the run a submission starts — this panel is replaced when you submit above',
}

const page = `<!doctype html>
<html>
<head>
<meta charset="utf-8">
<title>POC 28 — emitted A2UI surfaces</title>
<style>
  :root { --a2ui-font-family-title: system-ui, sans-serif; }
  body { font-family: system-ui, sans-serif; margin: 0; padding: 28px; background: #f4f4f5; color: #18181b; }
  h1 { font-size: 19px; margin: 0 0 4px; }
  p.lede { margin: 0 0 26px; color: #52525b; font-size: 13px; max-width: 70ch; line-height: 1.5; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(420px, 1fr)); gap: 20px; align-items: start; }
  section { background: #fff; border: 1px solid #e4e4e7; border-radius: 10px; padding: 18px; box-shadow: 0 1px 4px rgba(0,0,0,.06); }
  h2 { font-size: 13px; margin: 0 0 2px; font-family: ui-monospace, monospace; }
  .note { font-size: 12px; color: #71717a; margin: 0 0 14px; }
  .surface { background: var(--a2ui-color-surface, #fafafa); border-radius: 8px; padding: 14px; }
</style>
</head>
<body>
<h1>POC 28 — emitted A2UI surfaces</h1>
<p class="lede">Every surface below is produced by the deterministic Java emitter from a trace
record and a presentation declaration, then rendered by the unmodified official
<span style="font-family:ui-monospace,monospace">@a2ui/lit@0.17.0</span> renderer. No per-pack code
anywhere: the same emit call produced all of them.</p>
<div class="grid" id="grid"></div>
<script>window.__FIXTURES = ${JSON.stringify(fixtures.map((f) => ({ name: f.name, note: NOTE[f.name] || '', messages: JSON.parse(f.json) })))};</script>
<script src="bundle.js"></script>
<script>
for (const f of window.__FIXTURES) {
  const section = document.createElement('section')
  const h = document.createElement('h2')
  h.textContent = f.name
  const note = document.createElement('p')
  note.className = 'note'
  note.textContent = f.note
  const holder = document.createElement('div')
  holder.className = 'surface'
  section.append(h, note, holder)
  document.getElementById('grid').appendChild(section)
  window.renderA2ui(holder, f.messages)
}
</script>
</body>
</html>`

const server = http.createServer((req, res) => {
  const url = (req.url ?? '/').split('?')[0]
  if (url === '/' || url === '/index.html') {
    res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
    res.end(page)
    return
  }
  if (url === '/bundle.js') {
    res.writeHead(200, { 'content-type': 'text/javascript; charset=utf-8' })
    res.end(bundleJs)
    return
  }
  res.writeHead(404).end('not found')
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`${fixtures.length} surface(s) at http://127.0.0.1:${PORT}/`)
})
