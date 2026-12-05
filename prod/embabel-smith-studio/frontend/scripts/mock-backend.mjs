#!/usr/bin/env node
/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * A studio backend answered from fixtures, so the frontend can be driven end to end with no Spring
 * process, no database and no model endpoint. It serves the built SPA and the /api/* calls listed in
 * src/api/client.ts, each answered with the JSON in test-fixtures/api/ whose shape is the DTO in
 * src/api/types.ts.
 *
 *   node scripts/mock-backend.mjs [--port N] [--fixtures DIR] [--static DIR]
 *                                 [--fail /api/simulate ...] [--refuse /api/cost-settings ...]
 *
 * Fixtures are read per request and never cached, so editing one takes effect on the next call. A
 * route names its fixture (the ROUTES table below); a route with no fixture answers 404 and says
 * which filename would have answered it, so a gap is visible rather than silently invented.
 *
 * Two things are deliberately NOT plain fixtures. PUT /api/cost-settings is stateful — the map it is
 * handed becomes the map GET answers with — which is what lets a browser journey prove a price
 * survived a reload rather than living in the page. And a server failure is Spring's own error
 * envelope, carrying a named fixture's message when one exists, because the shape of a 500 is part
 * of what the frontend reads.
 *
 * --fail <route> answers that route 500 + the error envelope; --refuse <route> answers it HTTP 200
 * carrying ok:false — the two failure shapes the studio treats differently. Both repeat, and both
 * can be flipped at runtime through POST /__mock/scenario?fail=/api/simulate, which is how the
 * journey reaches an error state without a restart. GET /__mock/log is how it proves a call arrived.
 *
 * The bundle served is built into a directory outside the checkout, so no dev server is touched and
 * nothing in the repo is overwritten; the build is reused while no source file is newer than it.
 */

import { spawnSync } from 'node:child_process'
import { createServer } from 'node:http'
import { createReadStream, existsSync, readdirSync, readFileSync, statSync } from 'node:fs'
import net from 'node:net'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const FRONTEND = path.resolve(HERE, '..')
// The bundle lives outside the checkout: a build inside it would land in another agent's git status.
const BUILD_DIR = path.join(tmpdir(), 'embabel-smith-studio-e2e-dist')
const BUILD_TIMEOUT_MS = 180_000

const argv = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = argv.indexOf(`--${name}`)
  return i >= 0 && argv[i + 1] ? argv[i + 1] : fallback
}
const flags = (name) => {
  const out = []
  for (let i = 0; i < argv.length; i++) if (argv[i] === `--${name}` && argv[i + 1]) out.push(argv[i + 1])
  return out
}

const FIXTURES = path.resolve(opt('fixtures', path.join(FRONTEND, 'test-fixtures', 'api')))
const failRoutes = new Set(flags('fail').map(normalise))
const refuseRoutes = new Set(flags('refuse').map(normalise))

/** `/api/store/packs/coding/` and `/api/store/packs/coding` are one route here. */
function normalise(route) {
  return route.split('?')[0].replace(/\/+$/, '') || '/'
}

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

function fixture(name) {
  try {
    return JSON.parse(readFileSync(path.join(FIXTURES, name), 'utf8'))
  } catch {
    return undefined
  }
}

/** The first of `names` that exists on disk, else a 404 naming the one it would have been. */
function serve(route, ...names) {
  for (const name of names) {
    const body = fixture(name)
    if (body !== undefined) return [200, body]
  }
  return [404, envelope(route, `no fixture — answer it with test-fixtures/api/${names[0]}`)]
}

/** Spring's error attributes: the fields a Spring Boot 500 carries, no more. */
function envelope(route, message, status = 500) {
  return {
    timestamp: new Date().toISOString(),
    status,
    error: status >= 500 ? 'Internal Server Error' : 'Not Found',
    message,
    path: normalise(route),
  }
}

/**
 * The refusal body: the route's own refusal (or error) fixture, since the point of these is the
 * message the backend chose. A refusal is HTTP 200 carrying ok:false, and the previous state stands.
 */
function refusal(route) {
  const slug = slugOf(route)
  return fixture(`${slug}-refusal.json`) ?? fixture(`${slug}-error.json`) ?? { ok: false, settings: null, error: `refused by the fixture backend for ${normalise(route)}` }
}

function slugOf(route) {
  return normalise(route).replace(/^\/api\//, '').replace(/[^A-Za-z0-9]+/g, '-')
}

let prices = { ...(fixture('cost-settings-get.json')?.prices ?? {}) }
const costLog = []
const log = []

function record(entry) {
  log.push({ ...entry, at: new Date().toISOString() })
  if (log.length > 400) log.shift()
}

/**
 * METHOD /path → the fixture names that answer it, tried in order. Only the calls src/api/client.ts
 * makes for the workspace shell and the panes the journey walks are listed; the rest answer 404 with
 * the filename to create.
 */
const ROUTES = {
  'GET /api/status': ['status.json'],
  'GET /api/models': ['models.json'],
  'GET /api/sources': ['sources.json'],
  'GET /api/packs': ['packs.json'],
  'GET /api/goals': ['goals.json'],
  'GET /api/skills': ['skills.json'],
  'GET /api/store/packs': ['stored-packs.json'],
  'GET /api/storage-settings': ['storage-settings.json'],
  'POST /api/simulate': ['simulate-ok.json'],
  'POST /api/run': ['run-ok.json'],
  'POST /api/trust': ['check-trust.json'],
  'POST /api/loop/trigger': ['improve-ok.json'],
  'GET /api/store/discoveries': ['discoveries.json'],
  'GET /api/improve/candidates': ['candidates.json'],
  'GET /api/remote/bridges': ['bridges.json'],
}

const LOOP_STATUS = { running: false, autoPublish: false }

/** One API call → [status, body]. */
function api(method, pathname, search, body) {
  const route = normalise(pathname)
  const scenario = failRoutes.has(route) ? 'fail' : refuseRoutes.has(route) ? 'refuse' : ''

  if (route === '/api/cost-settings') {
    if (method === 'PUT') {
      costLog.push({ prices: body?.prices ?? {} })
      if (scenario === 'refuse') return [200, refusal(route)]
      // The whole map is replaced: a model the body omits is unpriced, not unchanged.
      prices = { ...(body?.prices ?? {}) }
      return [200, { ok: true, settings: { prices }, error: null }]
    }
    return [200, { prices }]
  }

  if (scenario === 'fail') {
    const named = fixture(`${slugOf(route)}-500.json`)
    return [500, envelope(route, named?.message ?? `the fixture backend is set to fail ${route}`)]
  }
  if (scenario === 'refuse') return [200, refusal(route)]

  const listed = ROUTES[`${method} ${route}`]
  if (listed) return serve(route, ...listed)

  if (method === 'GET' && route === '/api/traces') {
    const spec = search.get('spec') ?? ''
    return serve(route, `traces.${spec}.json`, 'traces.json')
  }
  const stored = /^\/api\/store\/packs\/([^/]+)$/.exec(route)
  if (stored && method === 'GET') {
    const name = decodeURIComponent(stored[1])
    return serve(route, `stored-pack.${name}.json`, 'stored-pack.json')
  }
  if (method === 'POST' && /^\/api\/store\/packs(\/import|\/upload)?$/.test(route)) {
    return [200, { ok: true, name: body?.pack?.manifest?.name ?? null, imported: [], failed: [], error: null }]
  }
  if (method === 'POST' && /^\/api\/improve\/candidates\/[^/]+\/(approve|reject)$/.test(route)) {
    return [200, { ok: true, location: null, error: null }]
  }
  if (method === 'POST' && (route === '/api/loop/start' || route === '/api/loop/stop')) return [200, LOOP_STATUS]
  if (method === 'GET' && route === '/api/loop/status') return [200, LOOP_STATUS]
  if (method === 'PUT' && route === '/api/loop/auto-publish') return [200, { ...LOOP_STATUS, autoPublish: !!body?.autoPublish }]
  if (method === 'PUT' && route === '/api/storage-settings') {
    return [200, { ok: true, settings: fixture('storage-settings.json') ?? { packDb: { url: body?.url ?? null, user: body?.user ?? null, password: null }, trace: { type: body?.traceType ?? 'jsonl', url: body?.traceUrl ?? null, user: null, password: null } }, error: null }]
  }
  // A POST the shell fires and ignores the answer to: succeeding it keeps a pane honest-but-empty.
  if (method === 'POST') return [200, { ok: true, error: null, errorCode: null }]

  return serve(route, `${slugOf(route)}.json`)
}

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.map': 'application/json; charset=utf-8',
  '.ico': 'image/x-icon',
}

function newestMtime(dir) {
  let newest = 0
  let entries = []
  try {
    entries = readdirSync(dir, { withFileTypes: true })
  } catch {
    return 0
  }
  for (const entry of entries) {
    if (entry.name === 'node_modules' || entry.name.startsWith('.')) continue
    const full = path.join(dir, entry.name)
    const mtime = entry.isDirectory() ? newestMtime(full) : (statSync(full, { throwIfNoEntry: false })?.mtimeMs ?? 0)
    if (mtime > newest) newest = mtime
  }
  return newest
}

/** The bundle to serve: an existing build no source file is newer than, else a fresh one. */
function staticRoot() {
  const forced = opt('static', process.env.E2E_STATIC_DIR ?? '')
  if (forced) return path.resolve(forced)
  const index = path.join(BUILD_DIR, 'index.html')
  const builtAt = statSync(index, { throwIfNoEntry: false })?.mtimeMs ?? 0
  const sourceAt = Math.max(
    newestMtime(path.join(FRONTEND, 'src')),
    ...['index.html', 'vite.config.ts', 'package.json'].map((f) => statSync(path.join(FRONTEND, f), { throwIfNoEntry: false })?.mtimeMs ?? 0),
  )
  if (builtAt && builtAt >= sourceAt) {
    console.log(`static   ${BUILD_DIR} (reused, built ${Math.max(0, Math.round((Date.now() - builtAt) / 1000))}s ago)`)
    return BUILD_DIR
  }
  const vite = path.join(FRONTEND, 'node_modules', 'vite', 'bin', 'vite.js')
  if (!existsSync(vite)) {
    console.error(`mock-backend: no vite in ${FRONTEND}/node_modules — run npm install there, or pass --static DIR`)
    process.exit(1)
  }
  console.log(`static   building the frontend into ${BUILD_DIR} ...`)
  const built = spawnSync(process.execPath, [vite, 'build', '--outDir', BUILD_DIR, '--emptyOutDir'], {
    cwd: FRONTEND,
    stdio: ['ignore', 'inherit', 'inherit'],
    timeout: BUILD_TIMEOUT_MS,
  })
  if (built.status !== 0 || !existsSync(index)) {
    console.error(`mock-backend: the frontend build failed (status ${built.status.status ?? built.status})`)
    process.exit(1)
  }
  return BUILD_DIR
}

const ROOT = staticRoot()

function json(res, status, payload) {
  res.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' })
  res.end(JSON.stringify(payload))
}

const server = createServer((req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1')
  const route = normalise(url.pathname)

  if (route.startsWith('/api/')) {
    const chunks = []
    req.on('data', (c) => chunks.push(c))
    req.on('end', () => {
      const raw = Buffer.concat(chunks).toString('utf8')
      let body
      try {
        body = raw ? JSON.parse(raw) : undefined
      } catch {
        body = { __unparsed: raw.slice(0, 200) }
      }
      record({
        method: req.method,
        path: url.pathname,
        search: url.search,
        body: raw.length > 4000 ? `${raw.slice(0, 4000)}…` : raw || undefined,
      })
      const [status, payload] = api(req.method, url.pathname, url.searchParams, body)
      json(res, status, payload)
      if (status >= 400) console.log(`  ${req.method} ${url.pathname} -> ${status} ${payload?.message ?? ''}`)
    })
    return
  }

  if (route === '/__mock/state') {
    return json(res, 200, { ok: true, prices, fail: [...failRoutes], refuse: [...refuseRoutes], fixtures: FIXTURES, static: ROOT, requests: log.length })
  }
  if (route === '/__mock/log') {
    return json(res, 200, { log, costLog })
  }
  if (route === '/__mock/scenario' && req.method === 'POST') {
    for (const key of ['fail', 'refuse']) {
      const value = url.searchParams.get(key)
      if (!value) continue
      if (value === 'none') {
        failRoutes.clear()
        refuseRoutes.clear()
      } else {
        ;(key === 'fail' ? failRoutes : refuseRoutes).add(normalise(value))
      }
    }
    return json(res, 200, { ok: true, fail: [...failRoutes], refuse: [...refuseRoutes] })
  }

  // Static file, with the fallback a client-side router needs for an extension-less path.
  const rel = path.normalize(decodeURIComponent(url.pathname)).replace(/^(\.\.[/\\])+/, '')
  let file = path.join(ROOT, rel)
  if (!file.startsWith(ROOT)) {
    res.writeHead(403, { 'content-type': 'text/plain' }).end('forbidden')
    return
  }
  if (!statSync(file, { throwIfNoEntry: false }) || statSync(file).isDirectory()) {
    if (path.extname(file)) {
      res.writeHead(404, { 'content-type': 'text/plain' }).end(`not found: ${url.pathname}`)
      return
    }
    file = path.join(ROOT, 'index.html')
  }
  res.writeHead(200, { 'content-type': MIME[path.extname(file)] ?? 'application/octet-stream', 'cache-control': 'no-store' })
  createReadStream(file).on('error', () => res.end()).pipe(res)
})

const PORT = Number(opt('port', 0)) || (await freePort())
server.listen(PORT, '127.0.0.1', () => {
  console.log(`mock    http://127.0.0.1:${server.address().port}`)
  console.log(`  fixtures ${FIXTURES}${existsSync(FIXTURES) ? '' : '   (MISSING — every /api call will 404)'}`)
  console.log(`  static   ${ROOT}`)
  if (failRoutes.size) console.log(`  fail     ${[...failRoutes].join(', ')}`)
  if (refuseRoutes.size) console.log(`  refuse   ${[...refuseRoutes].join(', ')}`)
  console.log(`  prices   ${JSON.stringify(prices)}`)
})

for (const sig of ['SIGINT', 'SIGTERM']) {
  process.on(sig, () => {
    server.close(() => process.exit(0))
    setTimeout(() => process.exit(0), 500).unref()
  })
}
