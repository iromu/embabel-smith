#!/usr/bin/env node
//
// Serves the interactive A2UI showcase without Spring Boot: the static page from src/main/resources
// plus two stub endpoints that stand in for the Java controller, so the whole interaction — type a
// topic, submit, watch the follow-up run render — works from `npm run serve` alone.
//
//   node scripts/serve-app.mjs [--port <n>]
//
// The showcase messages come from the fixture the Maven build writes (target/a2ui/showcase.json),
// so run the Maven build first. The follow-up is composed here in the same shape the Java emitter
// produces for the detail flow; it is a dev convenience, not the source of truth — the controller
// is.
import http from 'node:http'
import { readFileSync, existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { resolve, extname, normalize } from 'node:path'

const here = fileURLToPath(new URL('.', import.meta.url))
const frontend = resolve(here, '..')
const staticDir = resolve(frontend, '..', 'src', 'main', 'resources', 'static')
const showcaseFixture = resolve(frontend, '..', 'target', 'a2ui', 'showcase.json')
const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const PORT = Number(opt('port', 4173))

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
}

// Mirrors the detail flow the Java emitter composes for a follow-up run, so the stub answers in
// the same wire shape the real controller would.
const CATALOG_ID = 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json'
function buildFollowUp(topic) {
  const surfaceId = 'run-follow-up'
  const input = `topic: ${topic}`
  const output = `# ${topic}\n\nThe brief the follow-up run produced. This surface is the detail flow `
    + `rendering that run's record — composed by the same deterministic emitter, with no model call.`
  const text = (id, value) => ({ id, component: 'Text', text: value })
  const boundText = (id, path) => ({ id, component: 'Text', text: { '@path': path } })
  return [
    { version: '1.0', createSurface: { surfaceId, catalogId: CATALOG_ID } },
    {
      version: '1.0',
      updateComponents: {
        surfaceId,
        components: [
          { id: 'root', component: 'Column', children: ['goalLabel', 'goal', 'inputLabel', 'input', 'stepsLabel', 'steps', 'outputLabel', 'output'] },
          text('goalLabel', 'Goal'), boundText('goal', '/goal'),
          text('inputLabel', 'Asked for'), boundText('input', '/input'),
          text('stepsLabel', 'Steps'),
          { id: 'steps', component: 'List', children: { path: '/steps', componentId: 'step' } },
          { id: 'step', component: 'Row', children: ['stepName', 'stepStatus'] },
          boundText('stepName', 'name'), boundText('stepStatus', 'status'),
          text('outputLabel', 'Output'), boundText('output', '/output'),
        ],
      },
    },
    {
      version: '1.0',
      updateDataModel: {
        surfaceId,
        value: {
          goal: 'topicBriefProduced',
          input,
          steps: [{ name: 'writeBrief', status: 'completed' }],
          output,
        },
      },
    },
  ]
}

function sendJson(res, status, body) {
  res.writeHead(status, { 'content-type': 'application/json; charset=utf-8' })
  res.end(JSON.stringify(body))
}

function serveStatic(res, urlPath) {
  const rel = normalize(urlPath === '/' ? 'index.html' : urlPath).replace(/^([/\\])+/, '')
  const file = resolve(staticDir, rel)
  if (!file.startsWith(staticDir) || !existsSync(file)) {
    res.writeHead(404).end('not found')
    return
  }
  res.writeHead(200, { 'content-type': TYPES[extname(file)] ?? 'application/octet-stream' })
  res.end(readFileSync(file))
}

const server = http.createServer((req, res) => {
  const url = (req.url ?? '/').split('?')[0]
  if (req.method === 'GET' && url === '/api/showcase') {
    if (!existsSync(showcaseFixture)) {
      sendJson(res, 500, { error: `no showcase fixture at ${showcaseFixture} — run the Maven build first` })
      return
    }
    res.writeHead(200, { 'content-type': 'application/json; charset=utf-8' })
    res.end(readFileSync(showcaseFixture))
    return
  }
  if (req.method === 'POST' && url === '/api/action') {
    let body = ''
    req.on('data', (chunk) => { body += chunk })
    req.on('end', () => {
      try {
        const parsed = JSON.parse(body || '{}')
        const context = parsed.context ?? {}
        const topic = context.topic ?? context['topic'] ?? ''
        sendJson(res, 200, buildFollowUp(String(topic)))
      } catch (e) {
        sendJson(res, 400, { error: `bad action body: ${e.message}` })
      }
    })
    return
  }
  if (req.method === 'GET') {
    serveStatic(res, url)
    return
  }
  res.writeHead(405).end('method not allowed')
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`interactive showcase at http://127.0.0.1:${PORT}/`)
  if (!existsSync(showcaseFixture)) {
    console.warn(`warning: ${showcaseFixture} is missing — run the Maven build so /api/showcase can answer`)
  }
})
