// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { spawn } from 'node:child_process'
import net from 'node:net'
import { existsSync, readFileSync } from 'node:fs'

export const CHROME = process.env.CHROME ?? '/usr/bin/google-chrome-stable'

// 5173 is the Vite dev server, which reads source directly. 8080 is a Spring Boot server that serves
// a STALE prebuilt bundle — pointing a layout script there yields confident false contradictions, so
// the default is 5173 and every script prints the base it used. This harness never starts, restarts
// or stops that server: a layout run is read-only against it.
export const BASE = (process.env.BASE ?? 'http://localhost:5173').replace(/\/$/, '')

// Chrome's own geometry is asserted against the layout viewport, so a surviving scrollbar or a
// rounding difference is tolerated by this band, not hidden.
export const TOL = 2

// How much shorter the window goes for the resize half of the canvas checks. A canvas that fills a
// region loses this much height; a canvas with a hard-coded height loses nothing.
export const SHRINK = 200

// Routes the layout scripts walk. A canvas exists on three of them; the other two are ordinary panes
// standing in for the rest of the form/table panes.
export const ROUTES = [
  { path: '/', canvas: '.pw-canvas' },
  { path: '/process', canvas: '.pw-canvas' },
  { path: '/compose', canvas: '.compose-canvas' },
  { path: '/retrieve', canvas: null },
  { path: '/traces', canvas: null },
]

// The measured value is `m` (one route's geometry). A check returns true (pass) or false (fail);
// `detail` renders the numbers behind the verdict. `when` selects the routes a check applies to.
// `expect` states the invariant in words so a failure reads as a violated rule, not an opaque false.
export const CHECKS = [
  {
    name: 'docScrollZero',
    when: () => true,
    expect: 'document does not scroll (scroll offset after a scroll attempt is 0)',
    pass: (m) => m.scrolledTo === 0,
    detail: (m) => `scrolledTo=${m.scrolledTo}px docScroll=${m.docScroll}px`,
  },
  {
    name: 'headerFixedTop',
    when: () => true,
    expect: 'header sits at the top of the window, unmoved',
    pass: (m) => m.header && m.header.y === 0 && m.header.height > 0,
    detail: (m) => (m.header ? `header ${m.header.height}px @y${m.header.y}` : 'header missing'),
  },
  {
    name: 'statusBarFixedBottom',
    when: () => true,
    expect: 'status bar is pinned to the bottom of the window',
    pass: (m) => m.footer && Math.abs(m.footer.y + m.footer.height - m.innerHeight) <= TOL,
    detail: (m) => (m.footer ? `status ${m.footer.height}px @y${m.footer.y}` : 'status bar missing'),
  },
  {
    name: 'heroBandRetired',
    when: () => true,
    expect: 'no per-pane hero band above the content',
    pass: (m) => m.heroBand === false,
    detail: (m) => `pane-head band ${m.heroBand ? 'present' : 'absent'}`,
  },
  {
    name: 'chromeNamesPane',
    when: () => true,
    expect: 'chrome names the active pane',
    pass: (m) => m.paneNamed === true,
    detail: (m) => (m.paneNamed ? `named "${m.paneName}"` : 'no pane name in chrome'),
  },
  {
    name: 'canvasPresent',
    when: (r) => r.canvas !== null,
    expect: 'the flow canvas is mounted',
    pass: (m) => m.canvas !== null,
    detail: (m) => (m.canvas ? `canvas ${m.canvas.width}x${m.canvas.height} @${m.canvas.x},${m.canvas.y}` : 'canvas absent'),
  },
  {
    name: 'canvasWithinRegion',
    when: (r) => r.canvas !== null,
    expect: 'canvas fills its region without overflowing the frame (top below header, bottom above status bar)',
    pass: (m) =>
      m.canvas &&
      m.footer &&
      m.canvas.y >= (m.header ? m.header.height : 0) - TOL &&
      m.canvas.y + m.canvas.height <= m.footer.y + TOL,
    detail: (m) => (m.canvas && m.footer ? `canvas bottom ${m.canvas.y + m.canvas.height} vs status y${m.footer.y}` : 'n/a'),
  },
  {
    name: 'canvasTracksWindow',
    when: (r) => r.canvas !== null,
    expect: `canvas height follows the window (loses >=${Math.round(SHRINK * 0.8)}px when the window shrinks ${SHRINK}px)`,
    pass: (m) => m.canvasAtShortWindow != null && Math.abs(m.canvas.height - m.canvasAtShortWindow) >= SHRINK * 0.8,
    detail: (m) => `${m.canvas.height}px -> ${m.canvasAtShortWindow}px at short window`,
  },
  {
    name: 'canvasCornerClear',
    when: (r) => r.canvas !== null,
    expect: 'no page furniture covers a canvas corner (the surface chrome that floats there by design is exempt)',
    pass: (m) => m.cover === null,
    detail: (m) => (m.cover ? `covered by ${m.cover.map((c) => `${c.corner}:${c.tag}.${c.cls}`).join(', ')}` : 'corners clear'),
  },
]

// One route's geometry, measured inside the page. getBoundingClientRect is viewport-relative,
// matching elementFromPoint's coordinate space.
export const MEASURE = `(() => {
  const rect = (sel) => {
    const el = document.querySelector(sel)
    if (!el) return null
    const r = el.getBoundingClientRect()
    return { x: Math.round(r.x), y: Math.round(r.y), width: Math.round(r.width), height: Math.round(r.height) }
  }
  const se = document.scrollingElement || document.documentElement
  const docScroll = Math.max(0, se.scrollHeight - window.innerHeight)
  const docScrollW = Math.max(0, se.scrollWidth - window.innerWidth)
  // Prove the document itself can scroll: try to scroll it, read where it landed, restore.
  window.scrollTo(0, 999999)
  const scrolledTo = Math.round(window.scrollY || window.pageYOffset || 0)
  window.scrollTo(999999, 0)
  const scrolledToX = Math.round(window.scrollX || window.pageXOffset || 0)
  window.scrollTo(0, 0)
  // The shell is the workspace frame: shell__head / shell__foot are its own rules, and the
  // q-layout spellings stay as a fallback for any route that still renders a pane's own chrome.
  const header = rect('.shell__head') || rect('.studio-header') || rect('header.q-header')
  const footer = rect('.shell__foot') || rect('.studio-footer') || rect('footer.q-footer')
  const canvas = rect('.canvas-wrap') || rect('.pw-canvas') || rect('.compose-canvas')
  const heroBand = !!document.querySelector('.pane-head')
  // Pane identity must survive in chrome (crumb or status bar), per the app-shell spec. The shell
  // carries it as the spec/agent crumbs and the status bar's view name.
  const crumb = document.querySelector('[data-test="crumb-current"]')
  const statusRoute = document.querySelector('[data-test="status-route"]')
  const shellCrumb = document.querySelector('.crumb__here')
  const shellHere = document.querySelector('.fhere')
  const paneName =
    (crumb && crumb.textContent.trim()) ||
    (statusRoute && statusRoute.textContent.trim()) ||
    (shellCrumb && shellCrumb.textContent.trim()) ||
    (shellHere && shellHere.textContent.trim()) ||
    ''
  const paneNamed = paneName.length > 0
  let cover = null
  const canvasEl = document.querySelector('.canvas-wrap') || document.querySelector('.pw-canvas') || document.querySelector('.compose-canvas')
  if (canvasEl && canvas) {
    const corners = [
      ['top-left', canvas.x + 2, canvas.y + 2],
      ['top-right', canvas.x + canvas.width - 2, canvas.y + 2],
      ['bottom-left', canvas.x + 2, canvas.y + canvas.height - 2],
      ['bottom-right', canvas.x + canvas.width - 2, canvas.y + canvas.height - 2],
    ]
    const offenders = []
    for (const [name, px, py] of corners) {
      const hit = document.elementFromPoint(px, py)
      if (!hit) continue
      // An ancestor at the edge is a boundary artifact, not an occluder: the outermost pixel of a
      // box can resolve to the element that contains it. Only something that is neither the canvas,
      // its contents, nor its own ancestry covers it.
      if (hit === canvasEl || canvasEl.contains(hit) || hit.contains(canvasEl)) continue
      if (hit.closest('.studio-tabs, .studio-strip, .studio-panel, .studio-canvas-tools, .rail, .float, .insp, .panel, .legend')) continue
      const cls = typeof hit.className === 'string' ? hit.className : (hit.className && hit.className.baseVal) || ''
      offenders.push({ corner: name, tag: hit.tagName.toLowerCase(), cls: cls.split(/\\s+/)[0] || '' })
    }
    if (offenders.length) cover = offenders
  }
  // Horizontal fit, per chrome box: a box whose right edge passes the window is clipped, and a box
  // whose content is wider than itself scrolls sideways inside its own frame. The 9 frame invariants
  // are vertical, so this is the half they cannot see — reported as measurements, never as a verdict.
  // 'worst' names the descendant that reaches furthest right, because "the header overflows" is not
  // actionable and "the header's shortcuts button is 61px past its box" is.
  const worstPast = (el, edge) => {
    let w = null
    for (const c of el.querySelectorAll('*')) {
      const r = c.getBoundingClientRect()
      if (r.width === 0) continue
      if (r.right > edge + 1 && (!w || r.right > w.right)) {
        const cls = typeof c.className === 'string' ? c.className.trim().split(/\\s+/).slice(0, 2).join('.') : ''
        w = { right: Math.round(r.right), w: Math.round(r.width), tag: c.tagName.toLowerCase(), cls }
      }
    }
    return w
  }
  const fit = []
  // '.frame' comes last on purpose: the dedupe in the reporting scripts keeps the first box that
  // names a given culprit, and the frame's overflow is always somebody else's content.
  for (const sel of ['.shell__head', '.shell__foot', '.rail', '.panel', '.float', '.psurface', '.pane-stack', '.gen', '.frame']) {
    const el = document.querySelector(sel)
    if (!el) continue
    const r = el.getBoundingClientRect()
    const over = r.right - window.innerWidth
    const inner = el.scrollWidth - el.clientWidth
    if (over > 1 || r.left < -1 || inner > 1) {
      fit.push({ sel, x: Math.round(r.x), right: Math.round(r.right), over: Math.round(over), inner: Math.round(inner), worst: worstPast(el, r.right) })
    }
  }
  return {
    path: location.pathname,
    docScroll,
    docScrollW,
    scrolledTo,
    scrolledToX,
    innerWidth: window.innerWidth,
    innerHeight: window.innerHeight,
    header,
    footer,
    canvas,
    heroBand,
    paneNamed,
    paneName,
    cover,
    fit,
  }
})()`

/** Nothing is worth reporting against a target that is not there — exit 2 says "not run", not "pass". */
export function probeBase() {
  if (!existsSync(CHROME)) return `Chrome binary not found at ${CHROME} (set CHROME=...)`
  return null
}

export async function probeTarget() {
  try {
    await fetch(BASE, { method: 'GET' })
  } catch (e) {
    return `target ${BASE} unreachable (${e.message})`
  }
  return null
}

// A free loopback port for the DevTools endpoint.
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

// Never pattern-kill: a pkill over the profile path would kill every Chrome in a shared checkout.
export async function launchChrome(label = 'layout') {
  const port = await freePort()
  const userDataDir = `/tmp/${label}-${process.pid}-${Date.now()}`
  const args = [
    '--headless=new',
    '--disable-gpu',
    '--no-sandbox',
    `--remote-debugging-port=${port}`,
    `--user-data-dir=${userDataDir}`,
    'about:blank',
  ]
  const proc = spawn(CHROME, args, { stdio: 'ignore', detached: false })
  const child = { proc, port, userDataDir, killed: false }

  const stop = () => {
    if (child.killed) return
    child.killed = true
    try {
      child.proc.kill('SIGKILL')
    } catch {
      /* already gone */
    }
  }
  // Kill Chrome on EVERY exit path, including thrown failures and Ctrl-C.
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

  for (let i = 0; i < 80; i++) {
    try {
      const r = await fetch(`http://127.0.0.1:${port}/json/version`, { method: 'GET' })
      if (r.ok) return child
    } catch {
      /* not up yet */
    }
    await sleep(250)
  }
  stop()
  throw new Error('Chrome did not open a DevTools endpoint within 20s')
}

export function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms))
}

// Minimal CDP client over the page's own WebSocket: the page target is already scoped by the socket
// URL, so no flat sessions are needed.
async function connect(wsUrl) {
  const ws = new WebSocket(wsUrl)
  await new Promise((resolve, reject) => {
    ws.addEventListener('open', resolve, { once: true })
    ws.addEventListener('error', () => reject(new Error('WebSocket connect failed')), { once: true })
  })
  let nextId = 1
  const pending = new Map()
  ws.addEventListener('message', (ev) => {
    let msg
    try {
      msg = JSON.parse(ev.data)
    } catch {
      return
    }
    if (msg.id && pending.has(msg.id)) {
      const { resolve, reject } = pending.get(msg.id)
      pending.delete(msg.id)
      if (msg.error) reject(new Error(`${msg.method}: ${msg.error.message}`))
      else resolve(msg.result)
    }
  })
  const send = (method, params = {}) =>
    new Promise((resolve, reject) => {
      const id = nextId++
      pending.set(id, { resolve, reject })
      ws.send(JSON.stringify({ id, method, params }))
    })
  return {
    send,
    close: () => {
      try {
        ws.close()
      } catch {
        /* ignore */
      }
    },
  }
}

/** One tab, one page target, reused across routes and viewports. */
export async function openPage(chrome) {
  const res = await fetch(`http://127.0.0.1:${chrome.port}/json/new?about:blank`, { method: 'PUT' })
  const target = await res.json()
  if (!target.webSocketDebuggerUrl) throw new Error('no webSocketDebuggerUrl in /json/new response')
  const cdp = await connect(target.webSocketDebuggerUrl)
  await cdp.send('Page.enable')
  await cdp.send('Runtime.enable')
  return cdp
}

export function setViewport(cdp, width, height) {
  return cdp.send('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: 1, mobile: false })
}

/** Evaluate JS in the page and return its value (returnByValue, so no object ids to chase). */
export async function evalIn(cdp, expression) {
  const { result, exceptionDetails } = await cdp.send('Runtime.evaluate', {
    expression,
    returnByValue: true,
    awaitPromise: true,
  })
  if (exceptionDetails) {
    throw new Error(`page eval failed: ${exceptionDetails.text ?? exceptionDetails.exception?.description ?? 'unknown'}`)
  }
  return result.value
}

/** A real click on the first element matching `sel`, through the page's own event dispatch. */
export function clickIn(cdp, sel) {
  return evalIn(
    cdp,
    `(() => { const el = document.querySelector(${JSON.stringify(sel)}); if (!el) return false; el.click(); return true })()`,
  )
}

/**
 * A real hover: CDP synthesises a mouse move at the element's centre, so the browser's own hit
 * testing and Quasar's own hover listeners decide whether a tooltip appears. A dispatched
 * MouseEvent would prove less (it skips hit testing) and can pass over an element that is covered.
 */
export async function hoverIn(cdp, sel) {
  const centre = await evalIn(
    cdp,
    `(() => { const el = document.querySelector(${JSON.stringify(sel)}); if (!el) return null;
      const r = el.getBoundingClientRect();
      // A descendant at the centre is still the target under the pointer — the icon inside a button
      // is what the browser hits, and Quasar's hover listener sits on the button above it.
      const cx = Math.round(r.x + r.width / 2), cy = Math.round(r.y + r.height / 2);
      const hit = document.elementFromPoint(cx, cy);
      return { x: cx, y: cy, visible: r.width > 0 && r.height > 0 && !!hit && (hit === el || el.contains(hit)) } })()`,
  )
  if (!centre) return { ok: false, why: 'selector absent' }
  if (!centre.visible) return { ok: false, why: 'centre resolves to another element' }
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: centre.x, y: centre.y, button: 'none' })
  await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: centre.x + 1, y: centre.y, button: 'none' })
  return { ok: true, x: centre.x, y: centre.y }
}

// The reads the boot, the splash and the welcome-to-canvas open make, answered from
// test-fixtures/api — the same files the fixture journey serves. Order matters: the one-spec route
// is listed before the spec list, whose URL is a prefix of it.
const API_FIXTURES = [
  { match: '/api/store/agent-specs/', file: 'stored-agent-spec.coding.json' },
  { match: '/api/store/agent-specs', file: 'stored-agent-specs.json' },
  { match: '/api/store/specs', file: 'stored-specs.json' },
  { match: '/api/store/multi-agent-specs', file: 'multi-agent-specs.json' },
  { match: '/api/traces', file: 'traces.coding.json' },
  { match: '/api/status', file: 'status.json' },
  { match: '/api/models', file: 'models.json' },
  { match: '/api/skills', file: 'skills.json' },
  { match: '/api/sources', file: 'sources.json' },
  { match: '/api/cost-settings', file: 'cost-settings-get.json' },
]

/**
 * Answer the boot's reads inside the page, from the fixtures — the pattern layout-overlays
 * established. Without it the base's /api proxy decides what the app sees: an unreachable or wrong
 * backend hangs the splash, and the run would measure a screen that never settled. Registered
 * before the first navigation; every read not listed falls through to the real network.
 */
export async function seedApiFixtures(cdp) {
  const rules = API_FIXTURES.map(({ match, file }) => ({
    match,
    body: readFileSync(new URL(`../test-fixtures/api/${file}`, import.meta.url), 'utf8'),
  }))
  // The storage status has no fixture — the journey's backend answers it with a 404 too, which is
  // the state the app handles gracefully ("status unknown"). Answering it here keeps the splash
  // from waiting on whatever the proxy does with an unknown path.
  rules.push({ match: '/api/storage-status', body: '{"error":"no storage status fixture"}', status: 404 })
  const source = `(() => {
  const rules = ${JSON.stringify(rules)}
  const real = window.fetch.bind(window)
  window.fetch = (input, init) => {
    const url = typeof input === 'string' ? input : (input && input.url) || ''
    const hit = rules.find((r) => url.includes(r.match))
    if (hit) return Promise.resolve(new Response(hit.body, { status: hit.status ?? 200, headers: { 'content-type': 'application/json' } }))
    return real(input, init)
  }
})()`
  await cdp.send('Page.addScriptToEvaluateOnNewDocument', { source })
}

async function pollIn(cdp, expression, ms) {
  const t0 = Date.now()
  while (Date.now() - t0 < ms) {
    if (await evalIn(cdp, expression)) return true
    await sleep(150)
  }
  return false
}

/**
 * The journey's route into the workspace: the boot lands on the welcome screen, and the canvas only
 * exists after a stored spec is opened through the welcome screen's door. Selectors and steps
 * follow e2e-journey.mjs's openCodingSpec — the door, the dialog's row for the spec, the rail as
 * the canvas view's own proof — with JS clicks instead of pointer taps: this establishes the state
 * a measurement needs, it is not testing the click.
 */
export async function openSpec(cdp, { spec = 'coding' } = {}) {
  if (await evalIn(cdp, `!!document.querySelector('.rail')`)) return { ok: true, detail: 'the canvas view is already open' }
  const welcomed = await pollIn(cdp, `!!document.querySelector('[data-test="welcome-screen"]')`, 30000)
  if (!welcomed) return { ok: false, why: 'the boot never reached the welcome screen' }
  // The door stays disabled until the boot's catalog read lands; a click before that is swallowed.
  const door = await pollIn(cdp, `(() => { const d = document.querySelector('[data-test="welcome-open"]'); return !!d && !d.disabled })()`, 15000)
  if (!door) return { ok: false, why: 'the open-stored-specs door never enabled — the store listed no specs' }
  await clickIn(cdp, '[data-test="welcome-open"]')
  const listed = await pollIn(cdp, `!!document.querySelector('[data-test="welcome-spec"]')`, 8000)
  if (!listed) return { ok: false, why: 'the stored-specs dialog opened but listed no rows' }
  const wanted = await pollIn(cdp, `!!document.querySelector('[data-test="welcome-spec"][data-spec=${JSON.stringify(spec)}]')`, 3000)
  await clickIn(cdp, wanted ? `[data-test="welcome-spec"][data-spec="${spec}"]` : '[data-test="welcome-spec"]')
  // The rail is the canvas view's own chrome and appears only once the open has switched to it.
  const canvas = await pollIn(cdp, `!!document.querySelector('.rail')`, 10000)
  if (!canvas) return { ok: false, why: 'pressing the spec row never switched the view to the canvas' }
  // The dialog leaves on a transition; wait the backdrop out so a later click is not read as covered.
  await pollIn(cdp, `!document.querySelector('.q-dialog__backdrop')`, 4000)
  await sleep(400)
  return { ok: true, detail: `opened ${spec}` }
}

/**
 * Navigate to a route at one viewport and measure it. The settle is not decoration: Vue mounts
 * asynchronously and VueFlow renders the graph a frame later, so a measure taken at
 * readyState==='complete' sees an empty stage. `spec` opens a stored spec first — the state a
 * canvas route's geometry only exists in, the boot otherwise landing on the welcome screen.
 */
export async function measureRoute(cdp, route, vp, { shrink = SHRINK, spec = false } = {}) {
  await setViewport(cdp, vp.w, vp.h)
  await cdp.send('Page.navigate', { url: `${BASE}${route.path}` })
  for (let i = 0; i < 40; i++) {
    const ready = await evalIn(cdp, 'document.readyState')
    if (ready === 'complete') break
    await sleep(150)
  }
  await sleep(vp.settle ?? 900)
  if (spec) {
    const opened = await openSpec(cdp)
    if (!opened.ok) throw new Error(`cannot establish the spec-open state on ${route.path}: ${opened.why}`)
  }
  const value = await evalIn(cdp, MEASURE)
  if (!value || typeof value !== 'object') throw new Error(`measure failed on ${route.path}: ${JSON.stringify(value)}`)

  // The contract's resize half. A canvas whose height is a constant passes every static check while
  // failing this one, so it is measured here rather than assumed from the static box.
  if (value.canvas && route.canvas && shrink) {
    await setViewport(cdp, vp.w, Math.max(1, vp.h - shrink))
    await sleep(700)
    const again = await evalIn(cdp, MEASURE)
    value.canvasAtShortWindow = again?.canvas?.height ?? null
    await setViewport(cdp, vp.w, vp.h)
    await sleep(250)
  }
  return value
}

/**
 * Geometry of a named selector list, in the page's own coordinate space, rounded to whole pixels.
 * `list` is [{ name, sel, all? }] — `all` captures every match, indexed, so a repeated control
 * (the rail's buttons) is one entry per instance rather than only the first.
 */
export function captureBoxes(list) {
  const parts = list.map((e) =>
    e.all
      ? `out[${JSON.stringify(e.name)}] = [...document.querySelectorAll(${JSON.stringify(e.sel)})].slice(0, ${e.limit ?? 12}).map(box)`
      : `out[${JSON.stringify(e.name)}] = box(document.querySelector(${JSON.stringify(e.sel)}))`,
  )
  return `(() => {
  const box = (el) => { if (!el) return null; const r = el.getBoundingClientRect();
    return [Math.round(r.x), Math.round(r.y), Math.round(r.width), Math.round(r.height)] }
  const out = {}
  ${parts.join('\n  ')}
  return out
})()`
}
